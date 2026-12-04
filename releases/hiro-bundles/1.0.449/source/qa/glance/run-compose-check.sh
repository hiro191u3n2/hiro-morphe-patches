#!/usr/bin/env bash
set -euo pipefail
qa=$(cd "$(dirname "$0")" && pwd)
: "${KOTLIN_HOME:?Kotlin distribution with compose-compiler-plugin.jar}" "${PLATFORM_RUNNER:=$qa/../run-platform.sh}" "${RUNTIME_SOURCE_DIR:=$qa/../../src/card/runtime}" "${BRIDGE_FIXTURE:=$qa/../layout/SunsetBridgeTest.java}"
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
deps=${COMPOSE_DEPS:-$classes/deps}
mkdir -p "$deps"
google=https://dl.google.com/dl/android/maven2/androidx
central=https://repo.maven.apache.org/maven2/org/jetbrains/kotlinx
artifact() {
   local file=$1 url=$2 hash=$3
   if [[ ! -f "$deps/$file" ]]; then
      curl --fail --silent --show-error --location "$url" -o "$classes/input"
      if [[ $url == *.aar ]]; then unzip -p "$classes/input" classes.jar > "$classes/jar"; else mv "$classes/input" "$classes/jar"; fi
      echo "$hash  $classes/jar" | sha256sum --check --status
      cp "$classes/jar" "$deps/$file"
   fi
   echo "$hash  $deps/$file" | sha256sum --check --status
}
[[ $(unzip -p "$WEATHER_APK" META-INF/androidx.compose.runtime_runtime.version) == 1.12.1 ]]
[[ $(unzip -p "$WEATHER_APK" META-INF/androidx.glance_glance-appwidget.version) == 1.2.0 ]]
artifact runtime-android.jar "$google/compose/runtime/runtime-android/1.12.1/runtime-android-1.12.1.aar" c4dcec768c548c604d947a44c95c2d13a86971fae0d836dbf3cb5fb55355cbf6
artifact runtime-annotations.jar "$google/compose/runtime/runtime-annotation-android/1.12.1/runtime-annotation-android-1.12.1.aar" 3065e4c813d5f3dcd1a32fdcf8df7c14b27cf82596f410f8b16b66fac5444b74
artifact collection1.5.jar "$google/collection/collection-jvm/1.5.0/collection-jvm-1.5.0.jar" 70b35924e4babcdffa37d0e575ee039c56a2d97123342624c48b603233704341
artifact coroutines-core.jar "$central/kotlinx-coroutines-core-jvm/1.9.0/kotlinx-coroutines-core-jvm-1.9.0.jar" ad89c2892235e670f222d819cb3d81188143cb19a05b59df9889ae4269f5c70a
artifact coroutines-android.jar "$central/kotlinx-coroutines-android/1.9.0/kotlinx-coroutines-android-1.9.0.jar" bd783acd2f9738845d58380f46f45b5cde95d0cb03027d56725338b26bfc4d72
compose="$deps/runtime-android.jar:$deps/runtime-annotations.jar:$deps/collection1.5.jar:$deps/coroutines-core.jar:$deps/coroutines-android.jar"
"$KOTLIN_HOME/bin/kotlinc" -J-Xmx200m -J-XX:+UseSerialGC -J-XX:ActiveProcessorCount=2 -jvm-target 11 \
   -Xplugin="$KOTLIN_HOME/lib/compose-compiler-plugin.jar" -cp "$compose" "$qa/ActiveGlanceComposition.kt" -d "$classes/composition.jar"
export ROBO_CLASSPATH="$compose:$KOTLIN_HOME/lib/kotlin-stdlib.jar:$classes/composition.jar:$ROBO_CLASSPATH"
export QA_TEST_CLASS=ActiveGlanceClockTest
bash "$PLATFORM_RUNNER" "$qa/ActiveGlanceClockTest.java" "$BRIDGE_FIXTURE" "$RUNTIME_SOURCE_DIR"/{WeatherCard,HiroSunset,HiroLiveObservations,HiroLiveWeatherCard,HiroLiveGlanceClock}.java
