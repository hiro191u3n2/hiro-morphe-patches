#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")" && pwd)
: "${ROBO_CLASSPATH:?JUnit/Robolectric dependencies, including extracted AndroidX jars}"
: "${ROBO_SDK_DIR:?Directory with instrumented framework jars}"
: "${ANDROID_ALL:?AOSP framework compile jar}"
: "${WEATHER_APK:?Original or patched app APK}"
weather_apk=$(realpath "$WEATHER_APK")
if [[ $# -eq 0 ]]; then
    runtime="${RUNTIME_SOURCE_DIR:-$root/../../src/schedule/runtime}"
    set -- "$runtime/HiroLiveSchedule.java" "$runtime/HiroSharedWidgetLocation.java" "$root"/*.java
fi
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
mkdir -p "$out/com/android/tools"
cat > "$out/com/android/tools/test_config.properties" <<PROPS
android_merged_manifest=$root/manifest.xml
android_resource_apk=$weather_apk
android_custom_package=jp.co.yahoo.android.weather.type1
PROPS
cpbase="$ROBO_CLASSPATH:$ANDROID_ALL:$out"
opts=(-XX:+UseSerialGC -XX:ActiveProcessorCount=2 -XX:-UsePerfData)
java "${opts[@]}" -Xmx130m -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -cp "$cpbase" -d "$out" "$@"
java --add-opens java.base/java.io=ALL-UNNAMED "${opts[@]}" -Xmx350m -Drobolectric.offline=true -Drobolectric.dependency.dir="$ROBO_SDK_DIR" -cp "$cpbase" org.junit.runner.JUnitCore "${QA_TEST_CLASS:-ScreenRefreshTest}"
