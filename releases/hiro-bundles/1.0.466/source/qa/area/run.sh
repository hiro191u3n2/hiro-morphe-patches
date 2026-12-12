#!/usr/bin/env bash
set -eu
: "${ROBO_CLASSPATH:?JUnit and Robolectric classpath}" "${ROBO_SDK_DIR:?instrumented Android SDK directory}" "${ANDROID_ALL:?Android framework jar}"
here=$(cd "$(dirname "$0")" && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 \
    -cp "$ANDROID_ALL:$ROBO_CLASSPATH" -d "$out" "$here/../../renderer/RadarArea.java" "$here"/*.java
java -Xmx450m -XX:ActiveProcessorCount=2 -Drobolectric.offline=true \
    -Drobolectric.dependency.dir="$ROBO_SDK_DIR" -cp "$out:$ROBO_CLASSPATH:$ANDROID_ALL" \
    org.junit.runner.JUnitCore app.hiro.yradar.AreaTest
