#!/bin/bash
set -euo pipefail
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
test -c /dev/kvm
sudo chown "$(id -u):$(id -g)" /dev/kvm
sdkmanager --list --channel=0 > "$RUNNER_TEMP/packages"
img=$(awk -F'|' '{gsub(/ /,"",$1); if ($1~/^system-images;android-37(\.0)?;google_apis(_ps16k)?;x86_64$/)print $1}' "$RUNNER_TEMP/packages" | sort -u | head -1)
test -n "$img"
echo "$img"
df -h .
sdkmanager --install 'emulator' 'cmdline-tools;22.0' "$img" >/dev/null
export ANDROID_AVD_HOME="$RUNNER_TEMP/offline-avd"
mkdir -p "$ANDROID_AVD_HOME"
echo no | "$ANDROID_HOME/cmdline-tools/22.0/bin/avdmanager" create avd --name test37 --package "$img" --device pixel_5
cat "$ANDROID_AVD_HOME/test37.ini"
sed -i '/^disk\.dataPartition\.size/d' "$ANDROID_AVD_HOME/test37.avd/config.ini"
echo disk.dataPartition.size=5G >> "$ANDROID_AVD_HOME/test37.avd/config.ini"
emulator -list-avds
adb start-server
emulator -avd test37 -port 5554 -no-window -gpu swiftshader -no-audio -no-boot-anim -no-snapshot -cores 2 -memory 3072 -no-metrics >"$RUNNER_TEMP/bootlog" 2>&1 &
emupid=$!
trap 'tail -35 "$RUNNER_TEMP/bootlog"' ERR
for i in $(seq 1 180); do
 if ! kill -0 "$emupid" 2>/dev/null; then tail -35 "$RUNNER_TEMP/bootlog";exit 1;fi
 if [[ $(adb shell getprop sys.boot_completed 2>/dev/null|tr -d '\r') == 1 ]];then break;fi
 sleep 2
done
[[ $(adb shell getprop sys.boot_completed|tr -d '\r') == 1 ]]
[[ $(adb shell getprop ro.build.version.sdk|tr -d '\r') == 37 ]]
adb shell getprop ro.build.fingerprint
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
