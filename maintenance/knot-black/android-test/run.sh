#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
export PATH="$ANDROID_HOME/build-tools/37.0.0:$JAVA_HOME_21_X64/bin:$PATH"
cat > build/AndroidManifest.xml <<'EOF'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="org.hiropatches.blackprobe" android:versionCode="1" android:versionName="1"><uses-sdk android:minSdkVersion="29" android:targetSdkVersion="36"/><application android:debuggable="true" android:theme="@android:style/Theme.Material.NoActionBar" android:allowBackup="false"><activity android:name="org.hiropatches.blackprobe.ProbeActivity" android:exported="true"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity></application><instrumentation android:name="org.hiropatches.blackprobe.ProbeTest" android:targetPackage="org.hiropatches.blackprobe"/></manifest>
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
aapt2 dump xmltree --file AndroidManifest.xml build/check.apk | head -48
package=org.hiropatches.blackprobe
sleep 15
adb shell pm list users || true
for tries in $(seq 1 10); do
  user=$(adb shell am get-current-user 2>/dev/null | tr -d '\r' || true)
  if [[ $user =~ ^[0-9]+$ ]] && adb shell pm path android 2>/dev/null | grep -q 'package:'; then
    echo "Android user $user"
    if ! adb shell pm path --user "$user" "$package" | grep -q 'package:'; then
      timeout 45 adb install --no-incremental --no-streaming -t -r --user "$user" build/check.apk || true
      sleep 5
    fi
    adb shell pm list instrumentation "$package" || true
    if adb shell pm path --user "$user" "$package" | grep -q 'package:';then
      adb shell cmd package resolve-activity --user "$user" -n "$package/.ProbeActivity" || true
      timeout 35 adb shell am instrument --user "$user" -w "$package/.ProbeTest" 2>&1 | tr -d '\r' | tee build/test.txt || true
      if grep -Fxq 'PASS Android framework probe' build/test.txt; then exit 0;fi
      if grep -Fq 'AssertionError' build/test.txt; then exit 1;fi
      timeout 30 adb shell am start --user "$user" -W -n "$package/.ProbeActivity" || true
      sleep 4
      adb shell run-as "$package" --user "$user" cat files/result.txt | tr -d '\r' | tee build/activity.log || true
      if grep -Fxq 'PASS Android framework probe' build/activity.log;then exit 0;fi
      if grep -Fq 'AssertionError' build/activity.log;then exit 1;fi
    fi
  fi
  sleep 5
done
adb shell dumpsys package "$package" | head -100 || true
adb logcat -b crash -d | tail -70 || true
adb logcat -d | grep -i -E 'blackprobe|fatal exception' | tail -40 || true
exit 1
