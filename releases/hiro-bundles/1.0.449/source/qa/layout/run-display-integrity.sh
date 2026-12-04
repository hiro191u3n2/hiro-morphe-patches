#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")" && pwd)
: "${RUNTIME_SOURCE_DIR:=$root/../../src/card/runtime}"
: "${PLATFORM_RUNNER:=$root/../run-platform.sh}"
QA_TEST_CLASS=DisplayIntegrityTest bash "$PLATFORM_RUNNER" \
    "$RUNTIME_SOURCE_DIR/WeatherCard.java" "$RUNTIME_SOURCE_DIR/HiroLiveWeatherCard.java" \
    "$RUNTIME_SOURCE_DIR/HiroSunset.java" "$RUNTIME_SOURCE_DIR/HiroLiveObservations.java" \
    "$root/SunsetBridgeTest.java" "$root/DisplayIntegrityTest.java"
