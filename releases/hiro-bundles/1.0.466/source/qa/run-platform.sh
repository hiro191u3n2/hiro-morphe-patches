#!/usr/bin/env bash
# Supply the actual signed, patched Yahoo! Weather base APK so the render tests inflate its resources.
set -eu
here=$(cd "$(dirname "$0")"; pwd)
src=$(cd "$here/.."; pwd)
: "${ROBO_SDK_DIR:?instrumented SDK jars}" "${ROBO_CLASSPATH:?JUnit and Robolectric classpath}" "${ANDROID_ALL:?Android framework compile jar}" "${WEATHER_APK:?Patched base APK}"
for suite in schedule view; do
    out=$(mktemp -d)
    trap 'rm -rf "$out"' EXIT
    mkdir -p "$out/com/android/tools"
    printf 'android_merged_manifest=%s\nandroid_resource_apk=%s\nandroid_custom_package=jp.co.yahoo.android.weather.type1\n' "$here/platform/manifest.xml" "$WEATHER_APK" >"$out/com/android/tools/test_config.properties"
    cp="$ROBO_CLASSPATH:$ANDROID_ALL:$out"
    if [ "$suite" = schedule ]; then
        files=("$here"/platform/*.java)
        classes=(app.hiro.yradar.RadarScheduleTest)
    else
        files=("$src"/renderer/*.java "$here"/render/*.java)
        classes=(app.hiro.yradar.RadarViewTest app.hiro.yradar.LegacyOnUpgradeTest app.hiro.yradar.RadarMarkerTest app.hiro.yradar.MarkerPersistenceTest)
    fi
    java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -cp "$cp" -d "$out" "$src"/runtime/*.java "${files[@]}"
    java -Xmx420m -XX:ActiveProcessorCount=2 --add-opens java.base/java.io=ALL-UNNAMED -Drobolectric.offline=true -Drobolectric.dependency.dir="$ROBO_SDK_DIR" -cp "$cp" org.junit.runner.JUnitCore "${classes[@]}"
    rm -rf "$out"
    trap - EXIT
done
