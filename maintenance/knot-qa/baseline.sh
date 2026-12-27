#!/bin/bash
set -euo pipefail
echo '9eb9eba5041feda8d0088ad9b931f2f530b76fd36aa989d27f20c6adc960777d  releases/hiro-bundles/1.0.596/source.zip'|sha256sum -c -
unzip -q releases/hiro-bundles/1.0.596/source.zip -d candidate
cd candidate
q=../maintenance/knot-qa
cp "$q"/{Perf597,AuditProbe}.java probe/
cp "$q/run.sh" .
if [[ ! -f "$ANDROID_HOME/platforms/android-37.0/android.jar" || ! -d "$ANDROID_HOME/build-tools/37.0.0" ]]; then
 "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" 'platforms;android-37.0' 'build-tools;37.0.0' >/dev/null
fi
export QUICK_GUEST=1
sed -i '/^bash build.sh/,$d' run.sh
bash run.sh
ln -s old.mpp Hiro_Morphe_Patches_v1.0.596.mpp
mkdir -p qa bin compiled apiClasses
javac -proc:none -g:none -source 11 -target 11 -d apiClasses $(find api -name '*.java')
javac -proc:none -g:none -source 11 -target 11 -cp "knot.jar:apiClasses:android.jar:deps/*" -d compiled $(find runtime extra stock/runtime -name '*.java')
javac -proc:none -cp morphe.jar -d bin tools/*.java
bash apply.sh original.apk
bash assemble-probe.sh
bash "$q/boot.sh"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
adb install --no-incremental -t -g probe.apk
sed -i 's/^suites=.*/suites=(Perf)/' audit.sh
bash audit.sh baseline 597
grep 'KnotAudit: PASS Perf' baseline-Perf.log
