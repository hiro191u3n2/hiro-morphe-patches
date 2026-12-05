#!/bin/bash
set -euo pipefail
base=$(cd "$(dirname "$0")" && pwd)
src="${SCHEDULE_SOURCE_DIR:-$base/../../src/schedule}"
QA_TEST_CLASS=WorkBridgeTest bash "$base/run-platform.sh" "$src/runtime/HiroLiveRefreshWork.java" "$src/runtime/HiroLiveObservationRetry.java" \
    "$src/linkage/LiveWorker.java" "$base/bridge/WorkBridgeTest.java" "$base/bridge/WorkFixtures.java"
