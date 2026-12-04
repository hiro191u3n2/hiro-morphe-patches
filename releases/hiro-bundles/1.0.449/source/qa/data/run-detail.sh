#!/usr/bin/env bash
set -euo pipefail
qa=$(cd "$(dirname "$0")" && pwd)
for suite in SunsetCompatibilityTest SunsetIssueTest; do
    QA_TEST_CLASS="$suite" bash "${PLATFORM_RUNNER:-$qa/../run-platform.sh}" "${YAHOO_LINKAGE:-$qa/../../src/card/linkage/YahooTypes.java}" \
        "${RUNTIME_SOURCE_DIR:-$qa/../../src/card/runtime}/HiroSunset.java" "$qa/$suite.java"
done
