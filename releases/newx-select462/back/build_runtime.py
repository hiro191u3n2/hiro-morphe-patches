"""Build and verify the version-specific NewX Back runtime."""
import argparse
from pathlib import Path
import shutil
import subprocess
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZIP_STORED

HERE = Path(__file__).resolve().parent


def run(*args):
    subprocess.run(list(map(str, args)), check=True)


def build(tools, apk, output):
    with TemporaryDirectory() as directory:
        work = Path(directory)
        stubs, classes, dex, host = (work / name for name in ("stubs", "classes", "dex", "host"))
        for path in (stubs, classes, dex, host):
            path.mkdir()
        compiler = ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main"]
        runtime = sorted((HERE / "runtime").glob("*.java"))
        stub_sources = sorted((HERE / "stubs").rglob("*.java"))
        run(*compiler, "-source", "11", "-target", "11", "-cp", f"{tools}/android.jar:{tools}/morphe.jar", "-d", stubs, *stub_sources)
        run(*compiler, "-source", "11", "-target", "11", "-cp", f"{stubs}:{tools}/android.jar:{tools}/morphe.jar", "-d", classes, *runtime)
        jar = work / "runtime.jar"
        with ZipFile(jar, "w", ZIP_STORED) as archive:
            for path in sorted(classes.rglob("*.class")):
                archive.writestr(path.relative_to(classes).as_posix(), path.read_bytes())
        run("java", "-Xmx600m", "-cp", tools / "r8-8.7.18.jar", "com.android.tools.r8.D8", "--min-api", "28", "--lib", tools / "java-base.jar", "--lib", tools / "android.jar", "--classpath", tools / "morphe.jar", "--classpath", stubs, "--output", dex, jar)
        run(*compiler, "-cp", tools / "morphe.jar", "-d", host, HERE / "qa/VerifyRuntimeBack.java")
        run("java", "-Xmx700m", "-cp", f"{host}:{tools}/morphe.jar", "VerifyRuntimeBack", apk, dex / "classes.dex")
        host_stubs = sorted((HERE / "qa/host-stubs").rglob("*.java"))
        overridden = {path.relative_to(HERE / "qa/host-stubs") for path in host_stubs}
        host_sources = host_stubs + [path for path in stub_sources if path.relative_to(HERE / "stubs") not in overridden]
        run(*compiler, "-cp", tools / "morphe.jar", "-d", host, *host_sources, *runtime, HERE / "qa/BrowserReturn1248Test.java", HERE / "qa/RootBack1248Test.java")
        run("java", "-cp", f"{host}:{tools}/morphe.jar", "app.hiro.newx.back.BrowserReturn1248Test")
        run("java", "-cp", f"{host}:{tools}/morphe.jar", "RootBack1248Test")
        output.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(dex / "classes.dex", output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tools", type=Path, required=True)
    parser.add_argument("--apk", type=Path, required=True)
    parser.add_argument("--out", type=Path, default=HERE.parent / "assets/extensions/newx_back_exit_1248.mpe")
    args = parser.parse_args()
    build(args.tools.resolve(), args.apk.resolve(), args.out.resolve())
