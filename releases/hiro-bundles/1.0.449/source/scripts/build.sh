#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${TOOLS:?Directory with android.jar, java-base.jar and r8-8.7.18.jar}" "${ANDROID_API_JAR:?Android 36+ SDK jar}" "${BASE_MPP:?Released v448 aggregate}" "${BASE_CARD:?Released v448 card standalone}" "${BASE_SCHEDULE:?Released v448 scheduler standalone}" "${BASE_SIZES:?Released v448 size-correction standalone}"
export OUT="${OUT:-out}"
javac=(java -Xmx145m -XX:+UseSerialGC -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8)
jar=(java -Xmx90m -XX:+UseSerialGC -m jdk.jartool/sun.tools.jar.Main cf)
d8=(java -Xmx190m -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -cp "$TOOLS/r8-8.7.18.jar" com.android.tools.r8.D8)
for pack in card schedule sizes; do
    target="$OUT/$pack"
    android="$TOOLS/android.jar"
    if [[ "$pack" == schedule ]]; then android="$ANDROID_API_JAR"; fi
    mkdir -p "$target"/{linkage,runtime,rdex}
    find "$target"/{linkage,runtime,rdex} -type f -delete
    if [[ -d "src/$pack/linkage" ]]; then
        "${javac[@]}" -cp "$android" -d "$target/linkage" src/"$pack"/linkage/*.java
    fi
    "${jar[@]}" "$target/linkage.jar" -C "$target/linkage" .
    "${javac[@]}" -cp "$target/linkage.jar:$android" -d "$target/runtime" src/"$pack"/runtime/*.java
    "${jar[@]}" "$target/runtime.jar" -C "$target/runtime" .
    "${d8[@]}" --min-api 32 --classpath "$target/linkage.jar" --lib "$TOOLS/java-base.jar" --lib "$android" --output "$target/rdex" "$target/runtime.jar"
done
for pack in card schedule; do
    target="$OUT/$pack"
    android="$TOOLS/android.jar"
    if [[ "$pack" == schedule ]]; then android="$ANDROID_API_JAR"; fi
    mkdir -p "$target"/{provider,pdex}
    find "$target"/{provider,pdex} -type f -delete
    "${javac[@]}" -cp "$TOOLS/morphe.jar" -d "$target/provider" src/"$pack"/provider/*.java
    "${jar[@]}" "$target/provider.jar" -C "$target/provider" .
    "${d8[@]}" --min-api 26 --lib "$TOOLS/java-base.jar" --lib "$android" --output "$target/pdex" "$target/provider.jar"
done
unzip -p "$BASE_MPP" classes.dex > "$OUT/provider-before.dex"
java -Xmx200m -XX:+UseSerialGC -cp "$TOOLS/morphe.jar" scripts/CombineProviders.java "$OUT/provider-before.dex" "$OUT" "$OUT/provider-after.dex"
python3 scripts/package.py
