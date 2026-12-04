#!/usr/bin/env bash
set -euo pipefail
: "${ANDROID_JAR:?Android platform jar}" "${AAPT2:?aapt2 executable}" "${R8_JAR:?R8 jar}"
out=${1:-build}
src=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$out"/{classes,gen,dex}
# Remove obsolete bytecode when rebuilding in the same output directory.
find "$out/classes" -type f -name '*.class' -delete
"$AAPT2" compile --dir "$src/res" -o "$out/resources.zip"
"$AAPT2" link --manifest "$src/AndroidManifest.xml" -I "$ANDROID_JAR" -o "$out/resources.apk" --java "$out/gen" "$out/resources.zip"
java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8 -cp "$ANDROID_JAR" -d "$out/classes" $(find "$src/java" "$out/gen" -type f -name '*.java')
java -m jdk.jartool/sun.tools.jar.Main cf "$out/input.jar" -C "$out/classes" .
java -Xmx600m -cp "$R8_JAR" com.android.tools.r8.D8 --min-api 33 --lib "$ANDROID_JAR" --output "$out/dex" "$out/input.jar"
python3 - "$out" <<'PY'
import sys,zipfile,pathlib
p=pathlib.Path(sys.argv[1])
with zipfile.ZipFile(p/'resources.apk') as src,zipfile.ZipFile(p/'unsigned.apk','w') as dst:
 for item in src.infolist(): dst.writestr(item,src.read(item))
 dst.write(p/'dex/classes.dex','classes.dex',compress_type=zipfile.ZIP_DEFLATED)
PY
