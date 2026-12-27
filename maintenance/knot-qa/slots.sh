set -euo pipefail
cd candidate
q=../maintenance/knot-qa
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/build-tools/37.0.0:$PATH"
cp "$q/SlotAudit.java" probe/
sed -i '/case "Scroll":/i\                        case "Slots": SlotAudit.run(AuditProbe.this);break;' probe/AuditProbe.java
sed -i 's/suites=(Handoff .*/suites=(Slots Scroll)/' audit.sh
sed -i '/^keytool /d' assemble-probe.sh
rm -rf probe-dex probe-bin test-unsigned.apk
bash assemble-probe.sh
bash "$q/boot.sh"
adb install -t -g probe.apk
bash audit.sh slots 7901
