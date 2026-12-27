#!/bin/bash
set -eu -o pipefail
cd candidate
bash ../maintenance/knot-qa/boot.sh
bash verify-probe.sh
bash audit.sh initial 8191

export PATH="$ANDROID_HOME/platform-tools:$PATH"
adb shell input keyevent KEYCODE_HOME
adb uninstall dev.hiro.dottest
sha256sum Hiro_Morphe_Patches_v1.0.595.mpp
cp ../maintenance/knot-qa/{Companion,Further}.java probe/
sed -i '/case "Handoff":/i\                        case "Further": Further.run(AuditProbe.this,getIntent().getIntExtra("seed",88));break;' probe/AuditProbe.java
sed -i '/case "Handoff":/i\                        case "Companion": Companion.run(AuditProbe.this,getIntent().getIntExtra("seed",77));break;' probe/AuditProbe.java
sed -i '/^keytool /d' assemble-probe.sh
rm -rf probe-dex probe-bin test-unsigned.apk
bash assemble-probe.sh
adb install --no-incremental -t -g probe.apk
sed -i 's/^suites=(Handoff .*/suites=(Companion Further)/;s/am start -W /am start -W -f 0x10008000 /' audit.sh
for n in 700803 852210 2210991 3151890;do
 bash audit.sh "hold$n" "$n"
done
