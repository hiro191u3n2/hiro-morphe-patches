"""Build the X 12.50.0 providers, retaining all older selections."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
from zipfile import ZipFile, ZIP_STORED

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
def run(*args, **kwargs):
    subprocess.run(list(map(str, args)), check=True, **kwargs)


def belongs(name, owner):
    return name == owner + ".class" or name.startswith(owner + "$")


def build(args, work):
    tools = args.tools.resolve()
    baseline = args.base.resolve()
    prior = work / "prior.jar"
    prior.symlink_to(baseline)
    classes = work / "classes"
    classes.mkdir()
    dex = work / "dex"
    dex.mkdir()
    java = ["java", "-Xmx600m", "-XX:+UseSerialGC", "-XX:ActiveProcessorCount=2"]
    cli = tools / "provider.jar"
    sources = list((ROOT / "shared").glob("*.java"))
    for name in ("time", "ui", "back", "count", "video"):
        sources.extend(p for p in (ROOT / name / "src").rglob("*.java") if "1248" not in p.name)
    run(*java, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "11", "-target", "11",
        "-encoding", "UTF-8", "-cp", f"{cli}:{prior}", "-d", classes, *sorted(sources))
    with ZipFile(prior) as source:
        original = {name: source.read(name) for name in source.namelist()}
        if len(original) != len(source.namelist()):
            raise ValueError("Duplicate baseline entries")
    fresh = {p.relative_to(classes).as_posix(): p.read_bytes() for p in sorted(classes.rglob("*.class"))}
    if not all(name.startswith(("app/hiro/newx", "app/hiro/x1248/")) for name in fresh):
        raise ValueError("Out-of-scope source")
    payload = work / "providers.jar"
    with ZipFile(payload, "w", compression=ZIP_STORED) as output:
        for name, content in fresh.items():
            output.writestr(name, content)
    run(*java, "-cp", tools / "r8.jar", "com.android.tools.r8.D8", "--min-api", "26",
        "--lib", tools / "java-base.jar", "--lib", tools / "android.jar", "--classpath", cli,
        "--classpath", prior, "--output", dex, payload)
    before = work / "before.dex"
    before.write_bytes(original["classes.dex"])
    merged = work / "merged.dex"
    run(*java, "-cp", cli, HERE / "MergeProviders.java", before, dex / "classes.dex", merged)
    owners = set()
    owners.update(name[:-6] for name in fresh if "$" not in name)
    obsolete = {name for name in original if any(belongs(name, owner) for owner in owners)} - fresh.keys()
    manifest = original["META-INF/MANIFEST.MF"].decode()
    if manifest.splitlines().count("Version: " + args.base_version) != 1:
        raise ValueError("Wrong baseline manifest")
    fields = {"Version": args.version, "Timestamp": args.stamp,
              "Description": "Six X selections for 12.50.0-prod.01."}
    for name, value in fields.items():
        manifest, count = re.subn("^" + name + r": [^\r\n]+", name + ": " + value, manifest, flags=re.MULTILINE)
        if count != 1:
            raise ValueError("Missing manifest field " + name)
    updates = {**fresh, "classes.dex": merged.read_bytes(), "META-INF/MANIFEST.MF": manifest.encode()}
    assets = ROOT / "assets"
    updates.update({p.relative_to(assets).as_posix(): p.read_bytes() for p in assets.rglob("*_1250.mpe") if p.is_file()})
    candidate = work / "candidate.mpp"
    shutil.copyfile(baseline, candidate)
    if obsolete:
        run("zip", "-q", "-d", candidate, *sorted(obsolete))
    overlay = work / "overlay"
    for name, content in updates.items():
        path = overlay / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(content)
    run("zip", "-q", "-X", candidate, *sorted(updates), cwd=overlay)
    catalog_source = next(root / "maintenance/publication/BundleCatalog.java" for root in ROOT.parents
                          if (root / "maintenance/publication/BundleCatalog.java").is_file())
    catalog_classes = work / "catalog-classes"
    catalog_classes.mkdir()
    run(*java, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-encoding", "UTF-8",
        "-cp", cli, "-d", catalog_classes, catalog_source)
    def catalog(path):
        return subprocess.check_output(list(map(str, [*java, "-cp", f"{catalog_classes}:{cli}",
                                                      "BundleCatalog", path])))
    old_catalog = catalog(baseline)
    new_catalog = catalog(candidate)
    old_rows = set(old_catalog.decode().splitlines())
    new_rows = set(new_catalog.decode().splitlines())
    if old_rows != new_rows:
        raise ValueError("Unexpected change to selectable patch names")
    if sum(row.startswith("com.twitter.android\t") for row in new_rows) != 6:
        raise ValueError("Expected exactly six selectable X patches")
    catalog_name = "META-INF/hiro-publication/manager-catalog.tsv"
    updates[catalog_name] = new_catalog
    catalog_path = overlay / catalog_name
    catalog_path.parent.mkdir(parents=True, exist_ok=True)
    catalog_path.write_bytes(new_catalog)
    run("zip", "-q", "-X", candidate, catalog_name, cwd=overlay)
    with ZipFile(candidate) as output:
        expected = {**{n: d for n, d in original.items() if n not in obsolete}, **updates}
        if set(output.namelist()) != expected.keys() or len(output.namelist()) != len(expected):
            raise ValueError("Archive inventory differs")
        for name, content in expected.items():
            if output.read(name) != content:
                raise ValueError("Archive entry differs " + name)
    args.out.mkdir(parents=True, exist_ok=True)
    destination = args.out.resolve() / f"Hiro_Morphe_Patches_v{args.version}.mpp"
    os.replace(candidate, destination)
    print(destination, hashlib.sha256(destination.read_bytes()).hexdigest())


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tools", required=True, type=Path)
    parser.add_argument("--base", required=True, type=Path)
    parser.add_argument("--base-version", required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--stamp", required=True)
    parser.add_argument("--out", required=True, type=Path)
    options = parser.parse_args()
    options.out.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=options.out.resolve()) as temporary:
        build(options, Path(temporary))
