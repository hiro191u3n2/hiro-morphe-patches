#!/bin/bash
set -euo pipefail
base=$(cd "$(dirname "$0")" && pwd)
rt="${RUNTIME_SOURCE_DIR:-$base/../../src/schedule/runtime}"
QA_TEST_CLASS=AreaRecoveryTest bash "$base/run-platform.sh" "$rt/HiroLiveArea.java" "$rt/HiroLiveSchedule.java" "$rt/HiroWidgetStatus.java" "$rt/HiroSharedWidgetLocation.java" \
    "$base/HiroLiveRefreshWork.java" "$base/area/AreaFixtures.java" "$base/area/AreaRecoveryTest.java"
