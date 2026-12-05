#!/usr/bin/env bash
set -euo pipefail
qa=$(cd "$(dirname "$0")" && pwd)
runtime=${RUNTIME_SOURCE_DIR:-"$qa/../../src/card/runtime"}
QA_TEST_CLASS=ResolutionOrderTest bash "${PLATFORM_RUNNER:-$qa/../run-platform.sh}" \
    "${YAHOO_LINKAGE:-$qa/../../src/card/linkage/YahooTypes.java}" "$runtime/HiroSunset.java" \
    "$qa/ResolutionOrderTest.java"
