#!/bin/bash
set -euo pipefail
base=$(cd "$(dirname "$0")" && pwd)
rt="${RUNTIME_SOURCE_DIR:-$base/../../src/schedule/runtime}"
bash "$base/run-platform.sh" "$rt/HiroLiveSchedule.java" "$rt/HiroWidgetStatus.java" "$rt/HiroSharedWidgetLocation.java" "$rt/HiroLiveArea.java" "$base/area/AreaFixtures.java" "$base/ScreenRefreshTest.java" "$base/HiroLiveRefreshWork.java" "$base/LiveWidgetReceiver.java"
