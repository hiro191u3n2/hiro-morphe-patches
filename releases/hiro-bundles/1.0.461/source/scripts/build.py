"""Build the two NewX category provider payloads from the released aggregate."""
import argparse
import hashlib
import os
from datetime import datetime, timezone
from pathlib import Path
import re
import shutil
import subprocess
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZIP_STORED

SCOPE = re.compile(r"app/hiro/newx/patches/(?:NewXKeepCategoriesPatch|CategoryRetention1248)(?:\$[^/]+)?\.class")
MANIFEST = "META-INF/MANIFEST.MF"


def run(*args, cwd=None):
    subprocess.run(args, cwd=cwd, check=True)


def replace_manifest(raw, base_version, version, timestamp):
    manifest = raw.decode()
    fields = {
        "Version": version,
        "Description": "X timeline category retention for 12.48.1-prod.01.",
        "Timestamp": timestamp,
    }
    if manifest.splitlines().count("Version: " + base_version) != 1:
        raise ValueError("Wrong base version in MPP manifest")
    for name, value in fields.items():
        manifest, count = re.subn("^" + name + r": [^\r\n]+", name + ": " + value, manifest, flags=re.MULTILINE)
        if count != 1:
            raise ValueError("Missing or ambiguous manifest field " + name)
    return manifest.encode()


def build(args, temp):
    base = args.base.resolve()
    tools = args.tools.resolve()
    java = ["java", "-Xmx250m", "-XX:+UseSerialGC", "-XX:ActiveProcessorCount=2"]
    cli = tools / "morphe.jar"
    classes = temp / "classes"
    dex = temp / "dex"
    classes.mkdir()
    dex.mkdir()
    # Give javac a .jar input because some JDKs reject MPP as classpath archives.
    prior = temp / "aggregate.jar"
    prior.symlink_to(base)
    run(*java, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "11", "-target", "11", "-encoding", "UTF-8",
        "-cp", os.pathsep.join(map(str, (cli, prior))), "-d", classes,
        *(args.source / (n + ".java") for n in ["NewXKeepCategoriesPatch", "CategoryRetention1248"]))
    fresh = {p.relative_to(classes).as_posix(): p.read_bytes() for p in sorted(classes.rglob("*.class"))}
    if any(not SCOPE.fullmatch(name) for name in fresh):
        raise ValueError("Out-of-scope category provider source classes")
    provider_jar = temp / "category.jar"
    with ZipFile(provider_jar, "w", compression=ZIP_STORED) as dest:
        for name, data in fresh.items():
            dest.writestr(name, data)
    run(*java, "-cp", tools / "r8-8.7.18.jar", "com.android.tools.r8.D8", "--min-api", "26",
        "--lib", tools / "java-base.jar", "--lib", tools / "android.jar", "--classpath", cli,
        "--classpath", prior, "--output", dex, provider_jar)
    with ZipFile(base) as src:
        (temp / "before.dex").write_bytes(src.read("classes.dex"))
        original = set(src.namelist())
        if (len(original) != len(src.namelist()) or not {k for k in original if SCOPE.fullmatch(k)} <= fresh.keys()):
            raise ValueError("Invalid baseline or missing original provider")
        manifest = replace_manifest(src.read(MANIFEST), args.base_version, args.version, args.stamp)
    run(*java, "-cp", cli, Path(__file__).resolve().with_name("MergeCategory.java"),
        temp / "before.dex", dex / "classes.dex", temp / "after.dex")
    updates = {**fresh, "classes.dex": (temp / "after.dex").read_bytes(), MANIFEST: manifest}
    with ZipFile(base) as src:
        updates = {name: data for name, data in updates.items() if name not in original or data != src.read(name)}
    if not {"classes.dex", MANIFEST, "app/hiro/newx/patches/NewXKeepCategoriesPatch.class"} <= updates.keys():
        raise ValueError("MPP lacks expected provider change")
    tree = temp / "overlay"
    for name, data in updates.items():
        destination = tree / name
        destination.parent.mkdir(exist_ok=True, parents=True)
        destination.write_bytes(data)
        stamp = datetime.fromisoformat(args.stamp).replace(tzinfo=timezone.utc).timestamp()
        os.utime(destination, (stamp, stamp))
    bundle = temp / "candidate.mpp"
    shutil.copyfile(base, bundle)
    subprocess.run(["zip", "-q", "-X", str(bundle), *sorted(updates)], env={**os.environ, "TZ": "UTC"}, cwd=tree, check=True)
    with ZipFile(base) as src, ZipFile(bundle) as dest:
        expected = original.union(updates)
        if expected != set(dest.namelist()) or len(expected) != len(dest.namelist()):
            raise ValueError("Unexpected aggregate entry set")
        for name in dest.namelist():
            data = updates[name] if name in updates else src.read(name)
            if dest.read(name) != data:
                raise ValueError("Entry comparison failed for " + name)
    new_jar = temp / "verified.jar"
    new_jar.symlink_to(bundle)
    run(*java, "-cp", os.pathsep.join(map(str, (cli, new_jar))), Path(__file__).resolve().with_name("VerifyCategory.java"))
    output = args.out / ("Hiro_Morphe_Patches_v" + args.version + ".mpp")
    os.replace(bundle, output)
    with output.open("rb") as archive:
        print(f"{output} {hashlib.file_digest(archive, 'sha256').hexdigest()}")
    print("\n".join(sorted(updates)))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", required=True, type=Path)
    parser.add_argument("--tools", required=True, type=Path)
    parser.add_argument("--source", required=True, type=Path)
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--base-version", required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--stamp", required=True, help="UTC timestamp YYYY-MM-DDTHH:MM:SS")
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(dir=args.out) as d:
        build(args, Path(d).resolve())
