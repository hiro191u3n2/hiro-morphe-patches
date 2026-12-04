#!/bin/bash
set -euo pipefail
: "${ROBO_CLASSPATH:?Robolectric JUnit classpath}" "${ROBO_SDK_DIR:?Offline Robolectric Android jars directory}" "${ANDROID_ALL:?Android framework jar}" "${WEATHER_APK:?Original or patched Yahoo! Weather APK resource fixture}" "${HOURLY_SOURCE:?HourlyState.java source}"
ROBO_SDK_DIR=$(realpath "$ROBO_SDK_DIR");WEATHER_APK=$(realpath "$WEATHER_APK")
HOURLY_SOURCE=$(realpath "$HOURLY_SOURCE");ANDROID_ALL=$(realpath "$ANDROID_ALL")
cd "$(dirname "$0")"
classes=$(mktemp -d); trap 'rm -rf "$classes"' EXIT
mkdir -p "$classes/com/android/tools"
cat > "$classes/com/android/tools/test_config.properties" <<EOF
android_merged_manifest=$(pwd)/manifest.xml
android_resource_apk=$WEATHER_APK
android_custom_package=jp.co.yahoo.android.weather.type1
EOF
cpbase="$ROBO_CLASSPATH:$ANDROID_ALL:$classes"
java -XX:+UseSerialGC -Xmx120m -XX:ActiveProcessorCount=2 -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -cp "$cpbase" -d "$classes" "$HOURLY_SOURCE" HourlyPlatformTest.java
java --add-opens java.base/java.io=ALL-UNNAMED -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -Xmx220m -Drobolectric.offline=true -Drobolectric.dependency.dir="$ROBO_SDK_DIR" -cp "$cpbase" org.junit.runner.JUnitCore HourlyPlatformTest
