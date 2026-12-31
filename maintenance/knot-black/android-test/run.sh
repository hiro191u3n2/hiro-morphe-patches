#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
export PATH="$ANDROID_HOME/build-tools/37.0.0:$JAVA_HOME_21_X64/bin:$PATH"
cat > build/AndroidManifest.xml <<'EOF'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="org.hiropatches.blackprobe" android:versionCode="1" android:versionName="1"><uses-sdk android:minSdkVersion="29" android:targetSdkVersion="36"/><application android:debuggable="true" android:theme="@android:style/Theme.Material.NoActionBar" android:allowBackup="false"><activity android:name="qa.ProbeActivity" android:exported="true"/></application></manifest>
EOF
aapt2 link -I ../android.jar --manifest build/AndroidManifest.xml -o build/unpacked.apk
python3 - <<'PY'
import zipfile
with zipfile.ZipFile('build/probe.jar') as inp,zipfile.ZipFile('build/unpacked.apk','a') as out:
 for f in ['classes.dex','classes2.dex']:out.writestr(f,inp.read(f))
PY
zipalign -f 4 build/unpacked.apk build/input.apk
# One-off debug identity for the disposable probe in this emulator only.
keytool -genkeypair -keystore "$RUNNER_TEMP/test.jks" -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 2 -dname "CN=Android Debug,O=Android,C=US"
apksigner sign --ks "$RUNNER_TEMP/test.jks" --ks-pass pass:android --out build/check.apk build/input.apk
installed=no
sleep 10
for tries in $(seq 1 14);do
  if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)" = 1 ] && adb shell pm path android 2>/dev/null | grep -q 'package:'; then
    if timeout 50 adb install --no-incremental --no-streaming -t -r build/check.apk; then installed=yes;break;fi
  fi
  sleep 6
done
if [ "$installed" != yes ]; then
  adb logcat -b crash -d | tail -70
  adb shell service check package
  exit 1
fi
adb shell am start -W -n org.hiropatches.blackprobe/qa.ProbeActivity
for i in $(seq 1 20); do
  if adb shell run-as org.hiropatches.blackprobe cat files/result.txt >build/android.log 2>/dev/null && grep -Eq 'PASS Android framework probe|Exception|Error' build/android.log; then break; fi
  sleep 1
done
tr -d '\r' <build/android.log >build/test.txt
cat build/test.txt
if ! grep -Fxq 'PASS Android framework probe' build/test.txt;then adb logcat -d -s AndroidRuntime:E | tail -30; exit 1;fi
