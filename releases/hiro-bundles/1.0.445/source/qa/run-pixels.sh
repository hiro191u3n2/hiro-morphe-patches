#!/usr/bin/env bash
set -euo pipefail
qa_root=$(cd "$(dirname "$0")" && pwd)
: "${PREVIOUS_CARD_SOURCE:?Path to the v443 WeatherCard.java}"
: "${CARD_SOURCE:?Path to the sunset WeatherCard.java}"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp/qa/baseline"
sed 's/^package app.hiro.yahooweather.card;/package qa.baseline;/' "$PREVIOUS_CARD_SOURCE" > "$tmp/qa/baseline/WeatherCard.java"
QA_TEST_CLASS=SunsetPixelsTest "$qa_root/run-platform.sh" "$CARD_SOURCE" "$tmp/qa/baseline/WeatherCard.java" "$qa_root/SunsetPixelsTest.java"
