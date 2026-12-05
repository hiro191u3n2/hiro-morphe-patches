#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${TOOLS:?Directory containing the pinned jars}" "${BASE_MPP:?Released v1.0.459 aggregate}"
export OUT="${OUT:-$(pwd)/out}"
android="${ANDROID_API_JAR:-$TOOLS/android.jar}"
target="$OUT/schedule"
mkdir -p "$target"/{linkage,runtime,rdex,provider,pdex}
find "$target"/{linkage,runtime,rdex,provider,pdex} -type f -delete

javac=(java -Xmx145m -XX:+UseSerialGC -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8)
jar=(java -Xmx90m -XX:+UseSerialGC -m jdk.jartool/sun.tools.jar.Main cf)
d8=(java -Xmx190m -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -cp "$TOOLS/r8-8.7.18.jar" com.android.tools.r8.D8)

"${javac[@]}" -cp "$android" -d "$target/linkage" src/schedule/linkage/*.java
"${jar[@]}" "$target/linkage.jar" -C "$target/linkage" .
"${javac[@]}" -cp "$target/linkage.jar:$android" -d "$target/runtime" src/schedule/runtime/*.java
"${jar[@]}" "$target/runtime.jar" -C "$target/runtime" .
"${d8[@]}" --min-api 32 --classpath "$target/linkage.jar" --lib "$TOOLS/java-base.jar" --lib "$android" --output "$target/rdex" "$target/runtime.jar"

"${javac[@]}" -cp "$TOOLS/morphe.jar" -d "$target/provider" src/schedule/provider/*.java
"${jar[@]}" "$target/provider.jar" -C "$target/provider" .
"${d8[@]}" --min-api 26 --lib "$TOOLS/java-base.jar" --lib "$android" --output "$target/pdex" "$target/provider.jar"
unzip -p "$BASE_MPP" classes.dex > "$OUT/provider-before.dex"
java -Xmx200m -XX:+UseSerialGC -cp "$TOOLS/morphe.jar" scripts/CombineProviders.java "$OUT/provider-before.dex" "$OUT" "$OUT/provider-after.dex"
python3 scripts/package.py
