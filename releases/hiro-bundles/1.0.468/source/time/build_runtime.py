"""Build the 12.50.0 timestamp extension without packaging compile stubs."""
import argparse
import hashlib
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZIP_STORED

HERE = Path(__file__).resolve().parent


def run(*args):
    subprocess.run([str(arg) for arg in args], check=True)


def build(tools, output):
    with TemporaryDirectory() as work:
        root = Path(work)
        classes = root / "classes"
        dex = root / "dex"
        classes.mkdir()
        dex.mkdir()
        run("java", "-Xmx450m", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "11", "-target", "11",
            "-encoding", "UTF-8", "-d", classes, HERE / "runtime/NewXAbsoluteTime.java",
            *sorted((HERE / "stubs").glob("*.java")))
        jar = root / "runtime.jar"
        with ZipFile(jar, "w", compression=ZIP_STORED) as archive:
            for path in sorted((classes / "app/hiro/newx/runtime").glob("*.class")):
                archive.writestr(path.relative_to(classes).as_posix(), path.read_bytes())
        run("java", "-Xmx450m", "-cp", tools / "r8.jar", "com.android.tools.r8.D8",
            "--release", "--min-api", "26", "--lib", tools / "android.jar",
            "--lib", tools / "java-base.jar", "--classpath", classes,
            "--output", dex, jar)
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_bytes((dex / "classes.dex").read_bytes())
    print(output, hashlib.sha256(output.read_bytes()).hexdigest())


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tools", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    build(args.tools.resolve(), args.output.resolve())
