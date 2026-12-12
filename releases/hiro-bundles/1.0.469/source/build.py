"""Generate only the three Berry Instagram replacements for a Hiro patch bundle."""
import argparse
import subprocess
import tempfile
from pathlib import Path
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
CLASS = "app/hiro/berry/links/patches/InstagramPostLinkPatch.class"
SOURCE = "META-INF/hiro-berry-instagram/source/InstagramPostLinkPatch.java"


def build(base, tools, output, tmp):
    java = ["java", "-Xmx600m", "-XX:ActiveProcessorCount=2"]
    provider = tools / "provider.jar"
    source = HERE / "InstagramPostLinkPatch.java"
    old = tmp / "base.jar"
    old.symlink_to(base)
    with ZipFile(old) as z:
        before = z.read(CLASS)
        (tmp / "base.dex").write_bytes(z.read("classes.dex"))
    extra = '            new AppTarget("3.84.37", Collections.emptyMap(), false, null, null),\n'
    new_text = source.read_text(encoding="utf-8")
    if new_text.count(extra) != 1:
        raise ValueError("Expected one additional 3.84.37 target")
    original = tmp / source.name
    original.write_text(new_text.replace(extra, ""), encoding="utf-8")
    classes = tmp / "classes"
    classes.mkdir()
    compiler = [*java, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "11", "-target", "11",
                "-encoding", "UTF-8", "-proc:none", "-cp", f"{provider}:{old}", "-d", classes]
    subprocess.run([*compiler, original], check=True)
    if (classes / CLASS).read_bytes() != before:
        raise ValueError("Baseline provider differs. Check the input MPP and build tools.")
    subprocess.run([*compiler, source], check=True)
    dex = tmp / "dex"
    dex.mkdir()
    subprocess.run([*java, "-cp", tools / "r8.jar", "com.android.tools.r8.D8", "--min-api", "26",
                    "--lib", tools / "java-base.jar", "--lib", tools / "android.jar",
                    "--classpath", provider, "--classpath", old, "--output", dex, classes / CLASS],
                   check=True)
    subprocess.run([*java, "-cp", provider, HERE / "MergeBerry.java", tmp / "base.dex",
                    dex / "classes.dex", tmp / "merged.dex"], check=True)
    for entry, path in [(CLASS, classes / CLASS), ("classes.dex", tmp / "merged.dex"), (SOURCE, source)]:
        target = output / entry
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(path.read_bytes())


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ("base", "tools", "output"):
        parser.add_argument("--" + key, type=Path, required=True)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory() as work:
        build(args.base.resolve(), args.tools.resolve(), args.output.resolve(), Path(work))
