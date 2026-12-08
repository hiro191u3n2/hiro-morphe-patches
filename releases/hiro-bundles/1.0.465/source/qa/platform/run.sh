#!/usr/bin/env bash
# ROBO_CLASSPATH includes Robolectric/JUnit/AndroidX. ROBO_SDK_DIR holds SDK 36/37 instrumented jars.
set -euo pipefail
: "${ROBO_CLASSPATH:?}" "${ROBO_SDK_DIR:?}" "${ANDROID_ALL:?full AOSP framework jar}" "${ANDROID_SDK_JAR:?public Android API 36+ platform jar}" "${WEATHER_APK:?}"
here=$(cd "$(dirname "$0")" && pwd)
output=$(mktemp -d)
trap 'rm -rf "$output"' EXIT
mkdir -p "$output/com/android/tools"
cat > "$output/com/android/tools/test_config.properties" <<PROPS
android_merged_manifest=$here/manifest.xml
android_resource_apk=$(realpath "$WEATHER_APK")
android_custom_package=jp.co.yahoo.android.weather.type1
PROPS
java -Xmx350m -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 \
    -cp "$ROBO_CLASSPATH:$ANDROID_SDK_JAR:$ANDROID_ALL" -d "$output" \
    "$here"/../../runtime/*.java "$here"/RadarRenderer.java "$here"/RadarScheduleTest.java
java --add-opens java.base/java.io=ALL-UNNAMED -XX:+UseSerialGC -XX:ActiveProcessorCount=2 \
    -Xmx600m -Drobolectric.offline=true -Drobolectric.dependency.dir="$ROBO_SDK_DIR" \
    -cp "$output:$ROBO_CLASSPATH:$ANDROID_ALL" org.junit.runner.JUnitCore app.hiro.yradar.RadarScheduleTest
