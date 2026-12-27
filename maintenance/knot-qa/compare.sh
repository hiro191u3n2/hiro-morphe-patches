#!/bin/bash
set -euo pipefail
q=$PWD/maintenance/knot-qa
export PATH="$ANDROID_HOME/platform-tools:$PATH"
cd candidate
sha256sum Hiro_Morphe_Patches_v1.0.594.mpp
bash "$q/boot.sh"
cd ..
unzip -q releases/hiro-bundles/1.0.593/source.zip -d baseline
cd baseline
mkdir -p qa
cp -r ../candidate/apiClasses .
for f in deps morphe.jar android.jar compiled bin original.apk knot.jar;do ln -s ../candidate/$f "$f"; done
ln -s ../candidate/old.mpp Hiro_Morphe_Patches_v1.0.593.mpp
QUICK_GUEST=1 bash apply.sh original.apk
bash "$q/add.sh"
cp "$q/previous.java" probe/Boundary.java
cp ../candidate/probe/MarkProbe.java probe/MarkProbe.java
sed -i '/^keytool /d' assemble-probe.sh
bash assemble-probe.sh
adb install --no-incremental -t -g probe.apk
function own_logs {
 local appid
 appid=$(adb shell pm list packages -U dev.hiro.dottest | tr -d '\r' | sed -n 's/^package:dev.hiro.dottest uid://p')
 [[ "$appid" =~ ^[0-9]+$ ]]
 sed -i -E "s/adb logcat (--uid=[0-9]+ )?-d /adb logcat --uid=$appid -d /" audit.sh verify-probe.sh
}
own_logs
bash audit.sh base 8191
for kind in Speed List Stock Extra;do grep -F "KnotAudit: PASS $kind" "base-$kind.log"; done
for failure in 'MISSED mutated chatId' 'MISSED request alias' 'MISSED zone and millisecond boundary' 'MISSED latest incoming INTEGER' 'MISSED watermark INTEGER' 'MISSED grouped INTEGER';do
 grep -F "$failure" base-Boundary.log
done
for x in 'partial retry scheduled' 'binary timestamp' 'route type fallback' 'missing contacts incomplete' 'refresh open watermark' 'range query interrupted' 'metadata write barrier' 'metadata recovered';do grep -F "MISSED $x" base-Boundary.log; done
function crossed {
 adb shell input keyevent KEYCODE_HOME
 adb shell am force-stop dev.hiro.dottest
 adb logcat -c
 adb shell am start -W -f 0x10008000 -n dev.hiro.dottest/app.zipper.knot.MarkProbe
 for i in $(seq 1 48);do
  sleep .5
  adb logcat -d -s KnotMarkTest:I > crossed.log
  if grep -E 'KnotMarkTest: (FAIL|PASS API)' crossed.log;then break;fi
 done
 grep 'SWITCH' crossed.log
}
crossed
grep -F 'account boundary false' crossed.log
adb uninstall dev.hiro.dottest
cd ../candidate
adb install --no-incremental -t -g probe.apk
own_logs
bash audit.sh paired 8191
crossed
grep -F "KnotMarkTest: PASS API" crossed.log
bash "$q/mutate.sh"
own_logs
bash audit.sh restored 13887
crossed
grep -F "KnotMarkTest: PASS API" crossed.log
