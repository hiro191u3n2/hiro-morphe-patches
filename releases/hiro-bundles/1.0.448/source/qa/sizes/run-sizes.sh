#!/usr/bin/env bash
set -eu
root=$(cd "$(dirname "$0")" && pwd)
QA_TEST_CLASS=app.hiro.yahooweather.runtime.HostSizesTest bash "$root/run-platform.sh" "$root/../../src/sizes/runtime/LiveWidgetSizes.java" "$root/HostSizesTest.java"
