#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")" && pwd)
: "${RUNTIME_SOURCE_DIR:=$root/../../src/card/runtime}"
QA_TEST_CLASS=ObservationBridgeTest bash "$root/../run-platform.sh" \
    "$RUNTIME_SOURCE_DIR/WeatherCard.java" "$RUNTIME_SOURCE_DIR/HiroLiveWeatherCard.java" \
    "$RUNTIME_SOURCE_DIR/HiroSunset.java" "$RUNTIME_SOURCE_DIR/HiroLiveObservations.java" "$root/SunsetBridgeTest.java" "$root/ObservationBridgeTest.java"
