#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${TOOLS:?Directory with morphe.jar, android.jar, java-base.jar and r8-8.7.18.jar}" "${ANDROID_API_JAR:?Android 36+ SDK jar}" "${BASE_MPP:?Released v447 aggregate}" "${BASE_CARD:?Released v447 card standalone}" "${BASE_SCHEDULE:?Released v444 scheduler standalone}" "${BASE_SIZES:?Released v440 size-correction standalone}"
export OUT="${OUT:-out}"
javac=(java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8)
jar=(java -m jdk.jartool/sun.tools.jar.Main cf)
d8=(java -Xmx400m -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -cp "$TOOLS/r8-8.7.18.jar" com.android.tools.r8.D8)
for pack in card schedule sizes; do
    target="$OUT/$pack"
    android="$TOOLS/android.jar"
    if [[ "$pack" == schedule ]]; then android="$ANDROID_API_JAR"; fi
    mkdir -p "$target"/{provider,pdex,linkage,runtime,rdex}
    find "$target"/{provider,pdex,linkage,runtime,rdex} -type f -delete
    "${javac[@]}" -cp "$TOOLS/morphe.jar" -d "$target/provider" src/"$pack"/provider/*.java
    "${jar[@]}" "$target/provider.jar" -C "$target/provider" .
    "${d8[@]}" --min-api 26 --lib "$TOOLS/java-base.jar" --lib "$android" --output "$target/pdex" "$target/provider.jar"
    if [[ -d "src/$pack/linkage" ]]; then
        "${javac[@]}" -cp "$android" -d "$target/linkage" src/"$pack"/linkage/*.java
    fi
    "${jar[@]}" "$target/linkage.jar" -C "$target/linkage" .
    "${javac[@]}" -cp "$target/linkage.jar:$android" -d "$target/runtime" src/"$pack"/runtime/*.java
    "${jar[@]}" "$target/runtime.jar" -C "$target/runtime" .
    "${d8[@]}" --min-api 32 --classpath "$target/linkage.jar" --lib "$TOOLS/java-base.jar" --lib "$android" --output "$target/rdex" "$target/runtime.jar"
done
unzip -p "$BASE_MPP" classes.dex > "$OUT/base.dex"
java -Xmx400m -cp "$TOOLS/morphe.jar" scripts/CombineProviders.java "$OUT/base.dex" "$OUT" "$OUT/merged.dex"
python3 scripts/package.py
