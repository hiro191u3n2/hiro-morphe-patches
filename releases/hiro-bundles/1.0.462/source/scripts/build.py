"""Build a Yahoo! Weather 2x1 selection on the specified published Hiro MPP."""
import argparse
import hashlib
import os
import re
import shutil
import subprocess
from datetime import datetime, timezone
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZipInfo, ZIP_STORED

SCRIPTS = Path(__file__).resolve().parent
SOURCE = SCRIPTS.parent
JAVA = ["java", "-XX:-UsePerfData", "-Xmx300m", "-XX:+UseSerialGC", "-XX:ActiveProcessorCount=2"]
JAVAC = [*JAVA, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "11", "-target", "11", "-encoding", "UTF-8"]
RUNTIME = "extensions/yahoo_radar_2x1.mpe"
RESOURCES = "extensions/yahoo_radar_2x1_res.zip"
MANIFEST = "META-INF/MANIFEST.MF"
CATALOG = "META-INF/hiro-publication/manager-catalog.tsv"
PATCH = "jp.co.yahoo.android.weather.type1\tYahoo!天気\t2×1の雨雲レーダーを追加"


def run(*args, **kwargs):
    return subprocess.run([str(x) for x in args], check=True, **kwargs)


def pack(path, entries):
    with ZipFile(path, "w", compression=ZIP_STORED) as archive:
        for name, content in sorted(entries.items()):
            archive.writestr(ZipInfo(name), content)


def files_in(directory, pattern):
    return {p.relative_to(directory).as_posix(): p.read_bytes() for p in sorted(directory.rglob(pattern)) if p.is_file()}


def compile_jar(work, name, files, cp):
    if not files:
        raise ValueError("Missing " + name + " sources")
    directory = work / name
    directory.mkdir()
    run(*JAVAC, "-cp", os.pathsep.join(map(str, cp)), "-d", directory, *files)
    classes = files_in(directory, "*.class")
    jar = work / (name + ".jar")
    pack(jar, classes)
    return jar, classes


def build(args, work):
    tools = args.tools.resolve()
    android, cli = tools / "android.jar", tools / "provider-cli.jar"
    base = args.base.resolve()
    mppcp = work / "base.jar"
    mppcp.symlink_to(base)
    extra = []
    stubs = sorted((SOURCE / "linkage").rglob("*.java"))
    if stubs:
        extra.append(compile_jar(work, "linkage", stubs, [android])[0])
    runtime_files = sorted((SOURCE / "runtime").rglob("*.java")) + sorted((SOURCE / "renderer").rglob("*.java"))
    runtime_jar, _ = compile_jar(work, "runtime", runtime_files, [android, *extra])
    provider_jar, provider_classes = compile_jar(work, "provider", sorted((SOURCE / "patch" / "provider").rglob("*.java")), [cli, mppcp])
    if any(not k.startswith("app/hiro/yahooradar/patches/") for k in provider_classes):
        raise ValueError("Out-of-scope provider class")
    d8 = [*JAVA, "-cp", tools / "r8-8.7.18.jar", "com.android.tools.r8.D8",
          "--lib", tools / "java-base.jar", "--lib", android]
    for name, min_api, jar, cp in [("extension", 26, runtime_jar, extra), ("provider-dex", 26, provider_jar, [cli, mppcp])]:
        output = work / name
        output.mkdir()
        classpath = [arg for p in cp for arg in ("--classpath", p)]
        run(*d8, "--min-api", min_api, *classpath, "--output", output, jar)
    with ZipFile(base) as before:
        manifest = before.read(MANIFEST).decode()
        match = re.findall(r"^Version: (\d+\.\d+\.\d+)\r?$", manifest, re.MULTILINE)
        if match != [args.base_version]: raise ValueError("Wrong aggregate version " + repr(match))
        for field, value in {"Version":args.version, "Description":"Yahoo! JAPAN Weather compact rain radar widget.", "Timestamp":args.stamp}.items():
            manifest, count = re.subn("^" + field + r": [^\r\n]+", field + ": " + value, manifest, flags=re.MULTILINE)
            if count != 1: raise ValueError(field)
        (work / "base.dex").write_bytes(before.read("classes.dex"))
        old_catalog = before.read(CATALOG).decode().splitlines()
        original = set(before.namelist())
        if PATCH in old_catalog or original.intersection({RUNTIME, RESOURCES, *provider_classes}):
            raise ValueError("Radar patch already present")
    run(*JAVA, "-cp", cli, SCRIPTS / "MergeRadar.java", work / "base.dex", work / "provider-dex/classes.dex", work / "combined.dex")
    entries = files_in(SOURCE / "patch" / "res", "*")
    if not entries:
        raise ValueError("Missing compact widget resources")
    pack(work / "resources.zip", {"res/" + name: content for name, content in entries.items()})
    changes = {
        **provider_classes, RUNTIME:(work / "extension/classes.dex").read_bytes(), RESOURCES:(work / "resources.zip").read_bytes(),
        "classes.dex":(work / "combined.dex").read_bytes(), MANIFEST:manifest.encode(),
        CATALOG:("\n".join(sorted([*old_catalog, PATCH]))+"\n").encode(),
    }
    tree = work / "overlay"
    stamp = datetime.fromisoformat(args.stamp).replace(tzinfo=timezone.utc).timestamp()
    for name, data in changes.items():
        dest = tree / name
        dest.parent.mkdir(exist_ok=True, parents=True)
        dest.write_bytes(data)
        os.utime(dest,(stamp,stamp))
    bundle = work / "candidate.mpp"
    shutil.copyfile(base, bundle)
    run("zip","-q","-X",bundle,*sorted(changes),cwd=tree,env={**os.environ,"TZ":"UTC"})
    with ZipFile(base) as old, ZipFile(bundle) as new:
        if set(new.namelist()) != original | set(changes) or len(new.namelist()) != len(set(new.namelist())):
            raise ValueError("Unexpected archive entries")
        for name in new.namelist():
            expected = changes[name] if name in changes else old.read(name)
            if new.read(name) != expected:
                raise ValueError(name)
    expected_loader_rows = run(*JAVA,"-cp",cli,SCRIPTS / "BundleCatalog.java",base,capture_output=True,text=True).stdout.splitlines()
    actual_loader_rows = run(*JAVA,"-cp",cli,SCRIPTS / "BundleCatalog.java",bundle,capture_output=True,text=True).stdout.splitlines()
    if sorted([*expected_loader_rows, PATCH]) != sorted(actual_loader_rows):
        raise ValueError("Morphe JVM loader catalog differs from expected addition")
    dest = args.out.resolve() / ("Hiro_Morphe_Patches_v"+args.version+".mpp")
    os.replace(bundle, dest)
    with dest.open("rb") as handle: print(dest,hashlib.file_digest(handle,"sha256").hexdigest(),flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for option in ("base","out","tools"): parser.add_argument("--"+option,type=Path,required=True)
    for option in ("version","base-version","stamp"): parser.add_argument("--"+option,required=True)
    args=parser.parse_args()
    args.out.mkdir(parents=True,exist_ok=True)
    with TemporaryDirectory(dir=args.out.resolve()) as directory: build(args,Path(directory))
