#!/bin/bash
set -euo pipefail
q=$PWD/maintenance/knot-qa
export PATH="$ANDROID_HOME/platform-tools:$PATH"
cd candidate
echo '177df5700f6a3e7bf31c3b3b76ddd17838442d0dba74c32fc0f49d34ba8ef36e  Hiro_Morphe_Patches_v1.0.594.mpp' | sha256sum -c -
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
sed -i '/^keytool /d' assemble-probe.sh
bash assemble-probe.sh
adb install --no-incremental -t -g probe.apk
function own_logs {
 local appid
 appid=$(adb shell pm list packages -U dev.hiro.dottest | tr -d '\r' | sed -n 's/^package:dev.hiro.dottest uid://p')
 [[ "$appid" =~ ^[0-9]+$ ]]
 sed -i "s/adb logcat -d /adb logcat --uid=$appid -d /" audit.sh verify-probe.sh
}
own_logs
bash audit.sh base 8191
for kind in Speed List Stock Extra;do grep -F "KnotAudit: PASS $kind" "base-$kind.log"; done
for failure in 'MISSED mutated chatId' 'MISSED request alias' 'MISSED zone and millisecond boundary' 'MISSED latest incoming INTEGER' 'MISSED watermark INTEGER' 'MISSED grouped INTEGER';do
 grep -F "$failure" base-Boundary.log
done
adb uninstall dev.hiro.dottest
cd ../candidate
adb install --no-incremental -t -g probe.apk
own_logs
bash audit.sh paired 8191
bash "$q/mutate.sh"
bash audit.sh restored 13887
