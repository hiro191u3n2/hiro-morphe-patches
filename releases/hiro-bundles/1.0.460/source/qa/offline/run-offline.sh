#!/usr/bin/env bash
set -euo pipefail
qa=$(cd "$(dirname "$0")" && pwd)
: "${PLATFORM_RUNNER:=$qa/../run-platform.sh}"
: "${OFFLINE_RUNTIME:=$qa/../../src/schedule/runtime/HiroLiveOfflineDraw.java}"
: "${LIVE_WORKER_LINKAGE:=$qa/../../src/schedule/linkage/LiveWorker.java}"
QA_TEST_CLASS=OfflineDrawTest bash "$PLATFORM_RUNNER" "$OFFLINE_RUNTIME" "$LIVE_WORKER_LINKAGE" "$qa/../../src/schedule/runtime/HiroWidgetStatus.java" "$qa/OfflineDrawTest.java"
