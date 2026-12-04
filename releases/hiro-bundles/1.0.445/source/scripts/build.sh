#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${TOOLS:?Provide the directory containing morphe.jar, r8-8.7.18.jar, android.jar and java-base.jar}"
: "${BASE_MPP:?Provide the verified preceding aggregate MPP}"
: "${VERSION:?Provide the next aggregate version}"
export NAME=現在の天気ウィジェットの気温を大きく表示
export SRC="${SRC:-src}" OUT="${OUT:-out}"
mkdir -p "$OUT"/{provider,pdex,runtime,rdex,linkage}
find "$OUT/provider" "$OUT/pdex" "$OUT/runtime" "$OUT/rdex" "$OUT/linkage" -type f -delete
java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8 -cp "$TOOLS/morphe.jar" -d "$OUT/provider" "$SRC"/provider/*.java
java -m jdk.jartool/sun.tools.jar.Main cf "$OUT/provider.jar" -C "$OUT/provider" .
java -Xmx380m -XX:+UseSerialGC -cp "$TOOLS/r8-8.7.18.jar" com.android.tools.r8.D8 --min-api 26 --lib "$TOOLS/java-base.jar" --lib "$TOOLS/android.jar" --output "$OUT/pdex" "$OUT/provider.jar"
# These compile-only signatures describe the supported stock APK; never ship placeholder classes.
java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8 -cp "$TOOLS/android.jar" -d "$OUT/linkage" "$SRC"/linkage/*.java
java -m jdk.jartool/sun.tools.jar.Main cf "$OUT/linkage.jar" -C "$OUT/linkage" .
java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8 -cp "$OUT/linkage.jar:$TOOLS/android.jar" -d "$OUT/runtime" "$SRC"/runtime/*.java
java -m jdk.jartool/sun.tools.jar.Main cf "$OUT/runtime.jar" -C "$OUT/runtime" .
java -Xmx380m -XX:+UseSerialGC -cp "$TOOLS/r8-8.7.18.jar" com.android.tools.r8.D8 --min-api 32 --classpath "$OUT/linkage.jar" --lib "$TOOLS/java-base.jar" --lib "$TOOLS/android.jar" --output "$OUT/rdex" "$OUT/runtime.jar"
unzip -p "$BASE_MPP" classes.dex > "$OUT/base.dex"
java -cp "$TOOLS/morphe.jar" scripts/ReplaceProvider.java "$OUT/base.dex" "$OUT/pdex/classes.dex" "$OUT/merged.dex"
python3 scripts/package.py
