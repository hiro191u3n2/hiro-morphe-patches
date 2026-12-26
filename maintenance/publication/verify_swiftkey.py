"""Check standalone SwiftKey MPPs against the actual loader and Manager update logic."""
import re
import subprocess
from pathlib import Path
from zipfile import ZipFile

from bundle_badges import ALIASES, CATALOG, catalog, check, read_changes
from verify_manager import DESKTOP, SOURCE, HERE, fetch

PACKAGE = "com.touchtype.swiftkey.beta"
FIRST = "2.0.0"
LEGACY = "1.8.33"
VERSION = re.compile(r"[0-9]+\.[0-9]+\.[0-9]+")


def require(condition, message):
    if not condition:
        raise ValueError(message)


def key(version):
    require(VERSION.fullmatch(version), "Invalid version: " + version)
    return tuple(map(int, version.split(".")))


def history(folder, current, base_version, live_history=None):
    """Compile all the actual standalone sections, including the first three additions."""
    versions = sorted((p.name for p in folder.parent.iterdir()
                       if p.is_dir() and VERSION.fullmatch(p.name) and key(p.name) <= key(current)),
                      key=key, reverse=True)
    require(versions and versions[0] == current and versions[-1] == FIRST,
            "Incomplete SwiftKey release history")
    if current == FIRST:
        require(base_version == "1.0.586", "Unexpected initial Hiro base")
    else:
        require(len(versions) >= 2 and versions[1] == base_version,
                "Latest preceding SwiftKey release does not match the base MPP")
    entries, changes, selectors = [], [], set()
    for version in versions:
        path = folder.parent / version
        text = (path / "manager-entry.md").read_text(encoding="utf-8").strip()
        require(len(re.findall(r"(?m)^# \[", text)) == 1, "Expected one history entry for " + version)
        rows = catalog((path / "manager-android-catalog.tsv").read_text(encoding="utf-8"))
        require(len(rows) == 3 and all(row[0] == PACKAGE for row in rows),
                "Unexpected standalone package or patch count for " + version)
        changes_here = read_changes(path / "manager-changes.tsv")
        require(all(row[1] == PACKAGE for row in changes_here), "Unexpected package in SwiftKey changes")
        check(rows, changes_here, version, text)
        entries.append(text)
        selectors.update(map(tuple, rows))
        for kind, package, patch in changes_here:
            changes.append((version, kind, package, patch))
            selectors.add((package, "", patch))
    if live_history is not None:
        require(live_history.strip() == "\n\n".join(entries[1:]),
                "Previously reviewed SwiftKey entries differ from swiftkey-stable")
    return "\n\n".join(entries) + "\n", changes, selectors


def verify_swiftkey(mpp, original, current, entry, tmp, live_history=None):
    entry = Path(entry)
    folder = entry.parent
    require(folder.name == current and entry.name == "manager-entry.md", "Unexpected candidate entry")
    with ZipFile(mpp) as archive, ZipFile(original) as base:
        versions = [line[9:] for line in base.read("META-INF/MANIFEST.MF").decode().splitlines()
                    if line.startswith("Version: ")]
        require(len(versions) == 1, "Expected one base MPP manifest version")
        manifest = archive.read("META-INF/MANIFEST.MF").decode().splitlines()
        require([line for line in manifest if line.startswith("Version: ")] == ["Version: " + current]
                and "Name: Hiro SwiftKey Patches" in manifest, "Unexpected standalone MPP identity")
        require(len(archive.namelist()) == len(set(archive.namelist())), "Duplicate ZIP entries")
        expected = b"".join(row for row in base.read(CATALOG).splitlines(keepends=True)
                            if row.startswith(PACKAGE.encode() + b"\t"))
        require(archive.read(CATALOG) == expected, "Embedded Manager catalog changed")
        require({n for n in archive.namelist() if n.startswith("swiftkey/")} ==
                {n for n in base.namelist() if n.startswith("swiftkey/")}, "SwiftKey resources differ")
        require(archive.getinfo("extensions/swiftkey_japanese.mpe").file_size > 1000000,
                "Missing SwiftKey Japanese extension")
        require(archive.getinfo("classes.dex").file_size > 0, "Empty Android patch DEX")
        require(archive.testzip() is None, "Corrupted MPP ZIP")
    actual = catalog((folder / "manager-android-catalog.tsv").read_text(encoding="utf-8"))
    require(sorted(map(tuple, actual)) == sorted(map(tuple, catalog(expected.decode()))),
            "Android catalog differs from the loaded SwiftKey selection")
    markdown, changes, selectors = history(folder, current, versions[0], live_history)

    jar = tmp / "desktop.jar"
    fetch(DESKTOP, "2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce", jar)
    subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-cp", jar, "-d", tmp,
                    HERE / "BundleCatalog.java"], check=True)
    loaded = subprocess.check_output(["java", "-Xverify:all", "-cp", f"{tmp}:{jar}", "BundleCatalog", mpp])
    require(loaded == expected, "Morphe loader returned different selectable patches")
    for name, digest in {
        "ChangelogParser.kt": "dcc92d623e0cf9bb2acabfafdf5bfde1f459f7a8e8a8e363699fafe58c6adc11",
        "VersionUtils.kt": "5e4f363ec1285e57d131ded2f3e2ebcac938af5a7ef3e9816f267cc00c6dc3b7",
    }.items():
        fetch(SOURCE + name, digest, tmp / name)
    out = tmp / "check.jar"
    subprocess.run(["kotlinc", tmp / "ChangelogParser.kt", tmp / "VersionUtils.kt",
                    HERE / "ManagerBadges.kt", HERE / "HostConfig.kt", HERE / "BuildConfig.kt",
                    "-include-runtime", "-d", out], check=True)

    # Keep unrelated apps as controls, plus old selections and alternate SwiftKey labels.
    control = Path("releases/hiro-bundles/1.0.586/manager-android-catalog.tsv")
    selectors.update(map(tuple, catalog(control.read_text(encoding="utf-8"))))
    selectors.update((PACKAGE, label, actual[0][2]) for label in ALIASES[PACKAGE])
    matrix, hist = tmp / "catalog.tsv", tmp / "history.tsv"
    matrix.write_text("".join("\t".join(row) + "\n" for row in sorted(selectors)), encoding="utf-8")
    hist.write_text("".join("\t".join(row) + "\n" for row in changes), encoding="utf-8")
    aliases = tmp / "exceptions.tsv"
    aliases.write_text("")
    notes = tmp / "CHANGELOG.md"
    notes.write_text(markdown, encoding="utf-8")
    subprocess.run(["java", "-jar", out, matrix, notes, hist, LEGACY, current, aliases], check=True)
    print("Verified SwiftKey catalog, previous releases, skipped updates and same-version controls")
