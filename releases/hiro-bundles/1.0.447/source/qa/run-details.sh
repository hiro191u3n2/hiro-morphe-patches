#!/usr/bin/env bash
set -euo pipefail
qa_root=$(cd "$(dirname "$0")" && pwd)
: "${PREVIOUS_CARD_SOURCE:?Path to v446 WeatherCard.java}"
: "${CARD_SOURCE:?Path to v447 WeatherCard.java}"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
python3 "$qa_root/make-layers.py" "$tmp" "$PREVIOUS_CARD_SOURCE" "$CARD_SOURCE"
QA_TEST_CLASS=DetailPixelsTest bash "$qa_root/run-platform.sh" "$CARD_SOURCE" \
    "$tmp/qa/baseline/WeatherCard.java" "$tmp/qa/layers/old/WeatherCard.java" \
    "$tmp/qa/layers/latest/WeatherCard.java" "$qa_root/DetailPixelsTest.java"
