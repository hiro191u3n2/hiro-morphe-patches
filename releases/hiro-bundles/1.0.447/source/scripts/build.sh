#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${TOOLS:?Directory with morphe.jar, android.jar, java-base.jar and r8-8.7.18.jar}"
: "${BASE_MPP:?Previous verified aggregate}"
: "${BASE_STANDALONE:?Previous verified standalone Yahoo Live Card patch}"
export OUT="${OUT:-out}" VERSION="${VERSION:-1.0.447}"
mkdir -p "$OUT/renderer" "$OUT/dex"
find "$OUT/renderer" "$OUT/dex" -type f -delete
java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8 \
    -cp "$TOOLS/android.jar" -d "$OUT/renderer" src/runtime/WeatherCard.java
java -m jdk.jartool/sun.tools.jar.Main cf "$OUT/renderer.jar" -C "$OUT/renderer" .
java -Xmx320m -XX:+UseSerialGC -cp "$TOOLS/r8-8.7.18.jar" com.android.tools.r8.D8 \
    --min-api 32 --lib "$TOOLS/android.jar" --lib "$TOOLS/java-base.jar" --output "$OUT/dex" "$OUT/renderer.jar"
unzip -p "$BASE_MPP" extensions/yahoo_live_weather_card.mpe > "$OUT/previous.dex"
java -cp "$TOOLS/morphe.jar" scripts/ReplaceRenderer.java "$OUT/previous.dex" "$OUT/dex/classes.dex" "$OUT/updated.dex"
python3 scripts/package.py
