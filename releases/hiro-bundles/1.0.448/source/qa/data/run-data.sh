#!/usr/bin/env bash
set -euo pipefail
qa=$(cd "$(dirname "$0")" && pwd)
: "${PLATFORM_RUNNER:=$qa/../run-platform.sh}"
: "${RUNTIME_SOURCE_DIR:=$qa/../../src/card/runtime}"
: "${YAHOO_LINKAGE:=$qa/../../src/card/linkage/YahooTypes.java}"
for suite in DataOrderingTest LiveObservationTest; do
    QA_TEST_CLASS="$suite" bash "$PLATFORM_RUNNER" "$YAHOO_LINKAGE" "$RUNTIME_SOURCE_DIR/HiroSunset.java" \
        "$RUNTIME_SOURCE_DIR/HiroLiveObservations.java" "$qa/$suite.java"
done
