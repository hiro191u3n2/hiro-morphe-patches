#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export TOOLS="${TOOLS:?Set TOOLS to the directory containing morphe.jar, android.jar, java-base.jar and r8-8.7.18.jar}"
export BASE_MPP="${BASE_MPP:?Set BASE_MPP to the verified v1.0.439 MPP}"
export VERSION="${VERSION:-1.0.440}"
export NAME="現在の天気ウィジェットの文字崩れを補正"
export SRC="${SRC:-src}"
export OUT="${OUT:-out}"
mkdir -p "$OUT"/{provider,runtime,pdex,rdex}
find "$OUT/provider" "$OUT/runtime" "$OUT/pdex" "$OUT/rdex" -type f -delete
mapfile -t kotlin < <(find "$SRC/provider" -name '*.kt')
mapfile -t java < <(find "$SRC/provider" -name '*.java')
if (( ${#kotlin[@]} )); then
    "$TOOLS/kotlinc/bin/kotlinc" -jvm-target 11 -cp "$TOOLS/morphe.jar" -d "$OUT/provider" "${kotlin[@]}" "${java[@]}"
fi
if (( ${#java[@]} )); then
    java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8 -cp "$TOOLS/morphe.jar:$OUT/provider" -d "$OUT/provider" "${java[@]}"
fi
if (( ! ${#kotlin[@]} && ! ${#java[@]} )); then echo "Missing patch source" >&2; exit 1; fi
d8() {
    java -m jdk.jartool/sun.tools.jar.Main cf "$OUT/$1.jar" -C "$OUT/$1" .
    java -Xmx380m -XX:+UseSerialGC -cp "$TOOLS/r8-8.7.18.jar" com.android.tools.r8.D8 --min-api "$3" --lib "$TOOLS/java-base.jar" --lib "$TOOLS/android.jar" --output "$OUT/$2" "$OUT/$1.jar"
}
d8 provider pdex 26
mapfile -t runtime < <(find "$SRC/runtime" -name '*.java')
if (( ${#runtime[@]} )); then
    java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8 -cp "$TOOLS/android.jar" -d "$OUT/runtime" "${runtime[@]}"
    d8 runtime rdex 32
fi
unzip -p "$BASE_MPP" classes.dex > "$OUT/base.dex"
java -cp "$TOOLS/morphe.jar" scripts/MergeAdditionalPatch.java "$OUT/base.dex" "$OUT/pdex/classes.dex" "$OUT/merged.dex"
python3 scripts/package.py
