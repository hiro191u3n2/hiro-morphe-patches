#!/bin/bash
set -euo pipefail
export PATH="$ANDROID_HOME/platform-tools:$PATH"
cd candidate
echo '6f266dfa5ea1fd0fbe3a586bba8915111cbeaf14851422fba60b31f028066e8f  Hiro_Morphe_Patches_v1.0.595.mpp' | sha256sum -c -
cp ../maintenance/knot-qa/Companion.java probe/
cp ../maintenance/knot-qa/Retries.java probe/Handoff.java
sed -i '/case "Handoff":/i\                        case "Companion": Companion.run(AuditProbe.this,getIntent().getIntExtra("seed",77));break;' probe/AuditProbe.java
sed -i '/^keytool /d' assemble-probe.sh
rm -rf probe-dex probe-bin test-unsigned.apk
bash assemble-probe.sh
bash ../maintenance/knot-qa/boot.sh
adb install --no-incremental -t -g probe.apk
sed -i 's/^suites=(Handoff .*/suites=(Companion)/;s/am start -W /am start -W -f 0x10008000 /' audit.sh
sed -i 's/^suites=(Companion)/suites=(Handoff)/' audit.sh
bash audit.sh baseTest 17749
grep 'MISSED closed panel retry' baseTest-Handoff.log
sed -i 's/^suites=(Handoff)/suites=(Companion)/' audit.sh
for n in 915311;do
 bash audit.sh "hold$n" "$n"
done
