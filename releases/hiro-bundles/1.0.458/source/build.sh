#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${MORPHE_JAR:?Set MORPHE_JAR to the Morphe desktop/patcher jar}" "${R8_JAR:?Set R8_JAR to R8 8.7.18}" "${ANDROID_JAR:?Set ANDROID_JAR to Android SDK (API 36 or later)}" "${JAVA_BASE_JAR:?Set JAVA_BASE_JAR to the base JDK class library}"
kotlinc=${KOTLINC:-kotlinc}
out=${OUT:-out}
mkdir -p "$out"
stage=$(mktemp -d "$out/build.XXXXXX")
trap 'rm -rf "$stage"' EXIT
mkdir -p "$stage"/{provider,provider-dex,runtime,runtime-dex,linkage}
mapfile -d '' -t kotlin_sources < <(find src/main/kotlin -name '*.kt' -print0 | sort -z)
mapfile -d '' -t runtime_sources < <(find src/main/java -name '*.java' -print0 | sort -z)
mapfile -d '' -t linkage_sources < <(find src/linkage -name '*.java' -print0 2>/dev/null | sort -z)
if (("${#linkage_sources[@]}")); then
    java -m jdk.compiler/com.sun.tools.javac.Main -source 8 -target 8 -encoding UTF-8 -cp "$ANDROID_JAR" -d "$stage/linkage" "${linkage_sources[@]}"
fi
java -m jdk.compiler/com.sun.tools.javac.Main -source 8 -target 8 -encoding UTF-8 -cp "$stage/linkage:$ANDROID_JAR" -d "$stage/runtime" "${runtime_sources[@]}"
"$kotlinc" -J-Xmx300m -jvm-target 11 -language-version 2.0 -api-version 2.0 -Xmetadata-version=2.0.0 -Xlambdas=class -Xskip-metadata-version-check -cp "$MORPHE_JAR" -d "$stage/provider" "${kotlin_sources[@]}"
for kind in runtime provider; do
    java -m jdk.jartool/sun.tools.jar.Main cf "$stage/$kind.jar" -C "$stage/$kind" .
    options=(--min-api 26 --lib "$JAVA_BASE_JAR" --lib "$ANDROID_JAR")
    if [[ "$kind" == runtime ]]; then
        options=(--min-api 24 --lib "$JAVA_BASE_JAR" --lib "$ANDROID_JAR" --classpath "$stage/linkage")
    fi
    java -Xmx220m -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -cp "$R8_JAR" com.android.tools.r8.D8 "${options[@]}" --output "$stage/$kind-dex" "$stage/$kind.jar"
done
python3 scripts/package_component.py "$stage" "$out/Copy_SMS_Code_Android17.mpp"
