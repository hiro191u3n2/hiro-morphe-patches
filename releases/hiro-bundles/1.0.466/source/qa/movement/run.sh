#!/usr/bin/env bash
set -eu
: "${ROBO_CLASSPATH:?JUnit and Robolectric classpath}" "${ROBO_SDK_DIR:?instrumented Android SDK directory}" "${ANDROID_ALL:?Android framework jar}" "${WEATHER_APK:?patched Yahoo weather APK}"
here=$(cd "$(dirname "$0")" && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
mkdir -p "$out/com/android/tools"
printf 'android_merged_manifest=%s\nandroid_resource_apk=%s\nandroid_custom_package=jp.co.yahoo.android.weather.type1\n' "$here/../platform/manifest.xml" "$WEATHER_APK" >"$out/com/android/tools/test_config.properties"
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -cp "$ANDROID_ALL:$ROBO_CLASSPATH" -d "$out" \
    "${AREA_SOURCE:-$here/../../renderer/RadarArea.java}" "${RENDERER_SOURCE:-$here/../../renderer/RadarRenderer.java}" "$here/../../runtime/"*.java "$here/"*.java
java -Xmx450m -XX:ActiveProcessorCount=2 --add-opens java.base/java.io=ALL-UNNAMED -Drobolectric.offline=true \
    -Drobolectric.dependency.dir="$ROBO_SDK_DIR" -cp "$out:$ROBO_CLASSPATH:$ANDROID_ALL" \
    org.junit.runner.JUnitCore app.hiro.yradar.MovementTest
