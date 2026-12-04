#!/usr/bin/env bash
set -euo pipefail
qa_root=$(cd "$(dirname "$0")" && pwd)
: "${PREVIOUS_CARD_SOURCE:?Path to v445 WeatherCard.java}"
: "${CARD_SOURCE:?Path to v446 WeatherCard.java}"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp/qa/baseline"
sed 's/^package app.hiro.yahooweather.card;/package qa.baseline;/' "$PREVIOUS_CARD_SOURCE" > "$tmp/qa/baseline/WeatherCard.java"
QA_TEST_CLASS=HeaderPixelsTest bash "$qa_root/run-platform.sh" "$tmp/qa/baseline/WeatherCard.java" "$CARD_SOURCE" "$qa_root/HeaderPixelsTest.java"
