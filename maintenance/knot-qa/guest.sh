set -euo pipefail
cd candidate
export PATH="$ANDROID_HOME/platform-tools:$PATH"
bash ../maintenance/knot-qa/boot.sh
export PATH="$ANDROID_HOME/build-tools/37.0.0:$PATH"
bash verify-probe.sh
sed -i 's/suites=(Handoff/suites=(Perf Scroll Handoff/' audit.sh
bash audit.sh beta 1883
sed -i 's/suites=(Perf Scroll Handoff .*/suites=(Scroll)/' audit.sh
for n in 23254 419980;do bash audit.sh viewport$n $n;done
test "$(adb shell settings get global airplane_mode_on|tr -d '\r')" = 1
adb shell getprop ro.product.cpu.abilist
function start_check {
  local pkg="$1" variant="$2" cycle="$3"
  adb shell input keyevent KEYCODE_HOME
  adb shell am force-stop "$pkg"
  adb logcat -c
  local target
  target=$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$pkg" | tr -d '\r' | tail -1)
  case "$target" in "$pkg/"*) ;; *) echo "NO LAUNCHER $pkg $variant";return 1;; esac
  adb shell am start -W -n "$target" > status.txt || true
  sleep 3
  local live=0 top=0 errors=0
  if adb shell pidof "$pkg" > /dev/null;then live=1;fi
  if adb shell dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity|ResumedActivity|mCurrentFocus|mFocusedApp' | grep -F "$pkg/" >/dev/null;then top=1;fi
  adb logcat -b crash -d > crash.txt
  if grep -F "Process: $pkg," crash.txt;then errors=1;tail -24 crash.txt;fi
  echo "LAUNCH $pkg $variant $cycle process=$live top=$top crash=$errors $(grep 'Status:' status.txt|tr -d '\r')"
  test "$live$top$errors" = "110"
  grep -q "Status: ok" status.txt
}
for pkg in app.zipper.knot;do
  raw="$pkg.apk"
  patched="$pkg.out.apk"
  if [ "$pkg" = app.zipper.knot ];then raw=original.apk;patched=qa/all.apk;fi
  if [ ! -f "$patched" ];then echo "NO PATCH $pkg";continue;fi
  for version in original patched;do
    if [ "$version" = original ];then install="$raw";else
      zipalign -P 16 -f 4 "$patched" aligned2.apk
      apksigner sign --ks "$RUNNER_TEMP/guest-test-only.jks" --ks-pass pass:android --out local.apk aligned2.apk
      apksigner verify local.apk
      install=local.apk
    fi
    packageName=$(aapt2 dump badging "$install" | sed -n "s/^package: name='\([^']*\)'.*/\1/p")
    test "$packageName" = "$pkg"
    if ! adb install --no-incremental -t -g "$install";then echo "INSTALL ERROR $pkg $version";exit 1;fi
    start_check "$pkg" "$version" cold
    start_check "$pkg" "$version" restart
    adb uninstall "$pkg"
  done
done
