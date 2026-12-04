#!/bin/bash
set -euo pipefail
qa=$(cd "$(dirname "$0")" && pwd)
: "${CARD_SOURCE:?Path to the candidate WeatherCard.java}"
: "${PLATFORM_RUNNER:?Path to run-platform.sh}"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
python3 "$qa/wind-layer.py" "$CARD_SOURCE" "$tmp/qa/windlayer/WeatherCard.java"
QA_TEST_CLASS=WindCompassTest bash "$PLATFORM_RUNNER" "$CARD_SOURCE" "$tmp/qa/windlayer/WeatherCard.java" "$qa/WindCompassTest.java"
