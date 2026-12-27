#!/bin/bash
set -euo pipefail
echo 'dc6d7d8e5bbfe9862efb2bff49ace805d534f175eec9a7d8d2ba1e8eee3af3c3  releases/hiro-bundles/1.0.594/source.zip' | sha256sum -c -
unzip -q releases/hiro-bundles/1.0.594/source.zip -d candidate
cd candidate
q=../maintenance/knot-qa
bash "$q/add.sh"

if [[ ! -f "$ANDROID_HOME/platforms/android-37.0/android.jar" || ! -d "$ANDROID_HOME/build-tools/37.0.0" ]]; then
 "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" 'platforms;android-37.0' 'build-tools;37.0.0' >/dev/null
fi
export QUICK_GUEST=1

sed -i '/^bash build.sh/,$d' run.sh
sed -i 's/1\.0\.593/1.0.594/g;s/7c1138e6453e73967fdad43f40978ae9ee8d171a212aa56bb8f26ff43fbad440/e899dec1de5e5e23155b7e6f890d441ba5f85629d2aa73275646bcdb0cfadc89/g' run.sh
bash run.sh
ln -s old.mpp Hiro_Morphe_Patches_v1.0.594.mpp
mkdir -p qa bin compiled apiClasses
javac -proc:none -g:none -source 11 -target 11 -d apiClasses $(find api -name '*.java')
javac -proc:none -g:none -source 11 -target 11 -cp "knot.jar:apiClasses:android.jar:deps/*" -d compiled $(find runtime extra stock/runtime -name '*.java')
javac -proc:none -cp morphe.jar -d bin tools/*.java
bash apply.sh original.apk
bash assemble-probe.sh
bash "$q/boot.sh"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
adb install --no-incremental -t -g probe.apk
sed -i 's/suites=(Handoff Boundary Speed Stock List Extra)/suites=(Handoff)/' audit.sh
bash audit.sh baseline 17749
grep 'HANDOFF seed=' baseline-Handoff.log
grep 'KnotAudit: FAIL' baseline-Handoff.log
