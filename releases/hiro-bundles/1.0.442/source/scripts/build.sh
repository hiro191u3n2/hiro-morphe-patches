#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${TOOLS:?Provide the directory containing morphe.jar, r8-8.7.18.jar, android.jar and java-base.jar}"
: "${BASE_MPP:?Provide the verified preceding aggregate MPP}"
: "${VERSION:?Provide the next aggregate version}"
export NAME=時間別予報と週間予報を開いた状態で表示
export SRC="${SRC:-src}" OUT="${OUT:-out}"
mkdir -p "$OUT"/{provider,pdex,runtime,rdex}
find "$OUT/provider" "$OUT/pdex" "$OUT/runtime" "$OUT/rdex" -type f -delete
java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8 -cp "$TOOLS/morphe.jar" -d "$OUT/provider" "$SRC"/provider/*.java
java -m jdk.jartool/sun.tools.jar.Main cf "$OUT/provider.jar" -C "$OUT/provider" .
java -Xmx380m -XX:+UseSerialGC -cp "$TOOLS/r8-8.7.18.jar" com.android.tools.r8.D8 --min-api 26 --lib "$TOOLS/java-base.jar" --lib "$TOOLS/android.jar" --output "$OUT/pdex" "$OUT/provider.jar"
java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8 -cp "$TOOLS/android.jar" -d "$OUT/runtime" "$SRC"/runtime/*.java
java -m jdk.jartool/sun.tools.jar.Main cf "$OUT/runtime.jar" -C "$OUT/runtime" .
java -Xmx380m -XX:+UseSerialGC -cp "$TOOLS/r8-8.7.18.jar" com.android.tools.r8.D8 --min-api 32 --lib "$TOOLS/java-base.jar" --lib "$TOOLS/android.jar" --output "$OUT/rdex" "$OUT/runtime.jar"
unzip -p "$BASE_MPP" classes.dex > "$OUT/base.dex"
java -cp "$TOOLS/morphe.jar" scripts/MergeAdditionalPatch.java "$OUT/base.dex" "$OUT/pdex/classes.dex" "$OUT/merged.dex"
python3 scripts/package.py
