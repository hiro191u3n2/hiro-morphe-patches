#!/usr/bin/env bash
set -euo pipefail
qa_root=$(cd "$(dirname "$0")" && pwd)
: "${RUNTIME_SOURCE_DIR:=$qa_root/../../src/card/runtime}"
QA_TEST_CLASS=SunsetBridgeTest bash "$qa_root/../run-platform.sh" "$RUNTIME_SOURCE_DIR/WeatherCard.java" \
    "$RUNTIME_SOURCE_DIR/HiroLiveWeatherCard.java" "$RUNTIME_SOURCE_DIR/HiroSunset.java" "$RUNTIME_SOURCE_DIR/HiroLiveObservations.java" "$qa_root/SunsetBridgeTest.java"
