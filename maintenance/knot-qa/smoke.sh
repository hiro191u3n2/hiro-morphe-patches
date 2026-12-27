#!/bin/bash
set -euo pipefail
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/build-tools/37.0.0:$PATH"
cd candidate
export JAVA_TOOL_OPTIONS="-XX:ActiveProcessorCount=2 -Xmx1900m"
sha256sum Hiro_Morphe_Patches_v1.0.595.mpp
python3 - <<'PY'
import hashlib,subprocess,csv,json
from pathlib import Path
apps=['org.fossify.calendar','org.fossify.gallery','io.github.jd1378.otphelper','com.aurora.store']
fixtures=["https://github.com/FossifyOrg/Calendar/releases/download/1.12.2/calendar-25-foss-release.apk","2825816d0a972bd85eb289e556221293fadecfd3179a4a2531bde6f89c6f0238","https://github.com/FossifyOrg/Gallery/releases/download/1.14.3/gallery-52-foss-arm64-v8a-release.apk","9fd3e3ba6843825728872cc9e7ca236450fb207c69fe7423b7aeb83dca42da67","https://github.com/jd1378/otphelper/releases/download/v1.20.7/otp-helper--release-1.20.7--universal-55000-signed.apk","456c11810f4134fbacb00514836701b5dced8dc32e19dc87220884ef592b06f0","https://f-droid.org/repo/com.aurora.store_76.apk","fd9c75d90d0f4a7c132b9b4a5a2cf1992a45e03b8d8ff988b7dcfbc0db2c4d11"]

call=subprocess.check_call
for i,pkg in enumerate(apps):
 raw=pkg+'.apk'
 call(['curl','--retry','3','--retry-all-errors','-fsSL',fixtures[i*2],'-o',raw])
 assert hashlib.sha256(Path(raw).read_bytes()).hexdigest()==fixtures[i*2+1]
 with open(pkg+'.log','w') as log:
  try:call(['java','-jar','morphe.jar','patch','--validate','--unsigned','--save-original=OFF','-p','Hiro_Morphe_Patches_v1.0.595.mpp','-o',pkg+'.out.apk','-r',pkg+'.json',raw],stdout=log,stderr=log)
  except Exception:print("STAGE FAILED",pkg,Path(pkg+'.log').read_text()[-650:]);raise
 result=json.loads(Path(pkg+'.json').read_text())
 assert result["success"] and sorted(result["appliedPatches"])==sorted(set(v[2] for v in csv.reader(open("base.tsv"),delimiter="\t") if v[0]==pkg))
 print("STAGE",pkg,result["appliedPatches"])
PY
bash ../maintenance/knot-qa/boot.sh
test "$(adb shell settings get global airplane_mode_on|tr -d '\r')" = 1
adb shell getprop ro.product.cpu.abilist
function start_check {
  local pkg="$1" variant="$2" cycle="$3"
  adb shell input keyevent KEYCODE_HOME
  adb shell am force-stop "$pkg"
  adb logcat -c
  local target
  target=$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$pkg" | tr -d '\r' | tail -1)
  case "$target" in "$pkg/"*) ;; *) echo "NO LAUNCHER $pkg $variant";return 0;; esac
  adb shell am start -W -n "$target" > status.txt || true
  sleep 3
  local live=0 top=0 errors=0
  if adb shell pidof "$pkg" > /dev/null;then live=1;fi
  if adb shell dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity|ResumedActivity|mCurrentFocus|mFocusedApp' | grep -F "$pkg/" >/dev/null;then top=1;fi
  adb logcat -b crash -d > crash.txt
  if grep -F "Process: $pkg," crash.txt;then errors=1;tail -24 crash.txt;fi
  echo "LAUNCH $pkg $variant $cycle process=$live top=$top crash=$errors $(grep 'Status:' status.txt|tr -d '\r')"
}
for pkg in org.fossify.calendar org.fossify.gallery io.github.jd1378.otphelper com.aurora.store app.zipper.knot;do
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
    if ! adb install --no-incremental -t -g "$install";then echo "INSTALL ERROR $pkg $version";continue;fi
    start_check "$pkg" "$version" cold
    start_check "$pkg" "$version" restart
    adb uninstall "$pkg"
  done
done
