#!/bin/bash
set -euo pipefail
cd candidate
q=../maintenance/knot-qa
export PATH="$ANDROID_HOME/platform-tools:$PATH"
bash "$q/boot.sh"
cd ..
unzip -q releases/hiro-bundles/1.0.595/source.zip -d baseline
cd baseline
mkdir -p qa
cp -r ../candidate/apiClasses .
for f in deps morphe.jar android.jar compiled bin;do ln -s ../candidate/$f "$f"; done
ln -s ../candidate/old.mpp Hiro_Morphe_Patches_v1.0.595.mpp
curl -fsSL --retry 3 https://github.com/2b-zipper/Knot/releases/download/v3.3.1/Knot-v3.3.1.apk -o original.apk
echo 'e625a6f7888f0251389b381b6294d1cb9379f0b9d8ee6966db57b82dee00b899  original.apk'|sha256sum -c -
ENJARIFY_PYTHON=/usr/bin/python3 enjarify original.apk -o knot.jar >enjarify.log 2>&1
QUICK_GUEST=1 bash apply.sh original.apk
cp "$q"/{Scroll,AuditProbe}.java probe/
sed -i '/^keytool /d' assemble-probe.sh
bash assemble-probe.sh
adb install --no-incremental -t -g probe.apk
sed -i 's/suites=(Handoff .*/suites=(Scroll)/;s/then suites+=(Sweep)/then suites+=(Scroll)/' audit.sh
bash audit.sh baseline 1883
grep -E 'SCROLL .*leak=[1-9]' baseline-Scroll.log
grep -F 'AssertionError: viewport' baseline-Scroll.log
adb uninstall dev.hiro.dottest
mv qa older
rm Hiro_Morphe_Patches_v1.0.595.mpp
ln -s ../candidate/Hiro_Morphe_Patches_v1.0.596.mpp Hiro_Morphe_Patches_v1.0.596.mpp
echo 1.0.596 > version
mkdir qa
QUICK_GUEST=1 bash apply.sh original.apk
rm -rf probe-bin probe-dex test-unsigned.apk
bash assemble-probe.sh
adb install --no-incremental -t -g probe.apk
sed -i 's/then suites+=(Scroll)/then suites+=(List)/' audit.sh
bash audit.sh retained 1883
