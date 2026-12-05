#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
src="$here/../../src/schedule"
QA_TEST_CLASS=WidgetStatusTest bash "$here/../run-platform.sh" "$here/WidgetStatusTest.java" \
    "$src/runtime"/{HiroWidgetStatus,HiroWidgetDelivery,HiroLiveRenderWork,HiroLiveObservationRetry,HiroLiveRefreshWork}.java \
    "$src/linkage"/{GlanceDelivery,LiveWorker}.java "$here/../schedule/bridge/WorkFixtures.java"
