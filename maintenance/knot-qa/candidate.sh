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
cp "$q"/{ChatRows,DotRows,DotStore}.java runtime/app/zipper/knot/
cp "$q/StockExtras.java" stock/runtime/app/zipper/knot/
cp "$q"/{build.sh,pack.py,stage.py} .
echo 1.0.597 >version
echo 2026-12-27T09:40:00 >stamp
bash run.sh
bash assemble-probe.sh
python3 stage.py
