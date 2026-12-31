#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
test -s build/probe.jar
adb="${ADB:-adb}"
if [[ "$("$adb" shell getprop ro.kernel.qemu | tr -d '\r')" != 1 && "$("$adb" shell getprop ro.boot.qemu | tr -d '\r')" != 1 ]]; then
  echo 'Set ANDROID_SERIAL to an Android emulator.' >&2
  exit 1
fi
target="/data/local/tmp/knot-pure-black-probe-$$.jar"
trap '"$adb" shell rm -f "$target" >/dev/null' EXIT
"$adb" push build/probe.jar "$target"
"$adb" shell chmod 0444 "$target"
"$adb" shell "CLASSPATH=$target app_process /system/bin qa.FrameworkProbe" | tr -d '\r' | tee build/android.log
grep -Fxq 'PASS Android framework probe' build/android.log
