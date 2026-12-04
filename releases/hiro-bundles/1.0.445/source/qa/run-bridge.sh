#!/usr/bin/env bash
set -euo pipefail
qa_root=$(cd "$(dirname "$0")" && pwd)
: "${RUNTIME_SOURCE_DIR:?Directory containing WeatherCard.java, HiroLiveWeatherCard.java and HiroSunset.java}"
QA_TEST_CLASS=SunsetBridgeTest "$qa_root/run-platform.sh" "$RUNTIME_SOURCE_DIR/WeatherCard.java" \
    "$RUNTIME_SOURCE_DIR/HiroLiveWeatherCard.java" "$RUNTIME_SOURCE_DIR/HiroSunset.java" "$qa_root/SunsetBridgeTest.java"
