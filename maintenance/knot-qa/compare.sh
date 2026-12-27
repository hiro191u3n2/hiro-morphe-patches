#!/bin/bash
set -euo pipefail
q=$PWD/maintenance/knot-qa
export PATH="$ANDROID_HOME/platform-tools:$PATH"
cd candidate
sha256sum Hiro_Morphe_Patches_v1.0.595.mpp
bash "$q/boot.sh"
cd ..
unzip -q releases/hiro-bundles/1.0.594/source.zip -d baseline
cd baseline
mkdir -p qa
cp -r ../candidate/apiClasses .
for f in deps morphe.jar android.jar compiled bin original.apk knot.jar;do ln -s ../candidate/$f "$f"; done
ln -s ../candidate/old.mpp Hiro_Morphe_Patches_v1.0.594.mpp
QUICK_GUEST=1 bash apply.sh original.apk
bash "$q/add.sh"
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
bash audit.sh base 17749
for kind in Speed List Stock Extra Boundary;do grep -F "KnotAudit: PASS $kind" "base-$kind.log";done
for issue in "resume dot person" "resume mark group" "swap dots" "swap marks" "await owner" "unmarked idle" "overlap retry" "cancel write" "owner write" "restore mode" "gesture route" "expired status" "closed panel retry" "nonstandard id" "route label" "mark repair" "invalid account isolation" "interrupted volume" "second window dot" "second window mark" "restart fence" "trailing event" "contact official TEXT" "stale UI delivery" "future receipt" "six day receipt" "deadline overflow" "invalid mark clock" "repair mark clock" "malformed shortcut true" "shortcut recovery true";do
 grep -F "MISSED $issue" base-Handoff.log
done
adb uninstall dev.hiro.dottest
cd ../candidate
adb install --no-incremental -t -g probe.apk
own_logs
bash audit.sh paired 17749
bash "$q/mutate.sh"
own_logs
bash audit.sh restored 70171
