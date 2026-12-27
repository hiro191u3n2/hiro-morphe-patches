#!/bin/bash
set -euo pipefail
echo 'e37c83f62ef6c68a224714d63fe4b436e659535fd5b5fecbe1ff9ab5b012eb8e  releases/hiro-bundles/1.0.595/source.zip'|sha256sum -c -
unzip -q releases/hiro-bundles/1.0.595/source.zip -d candidate
cd candidate
q=../maintenance/knot-qa
mkdir -p host/compat
cp "$q"/{Knot340.java,Adapt.java,adapt.sh} host/compat/
cp "$q"/{ChatRows,DotRows,MarkRows}.java runtime/app/zipper/knot/
cp "$q"/{run.sh,build.sh,pack.py,stage.py} .
cp "$q"/{Scroll,AuditProbe}.java probe/
echo 1.0.596 >version
echo 2026-12-27T08:54:00 >stamp
if [[ ! -f "$ANDROID_HOME/platforms/android-37.0/android.jar" || ! -d "$ANDROID_HOME/build-tools/37.0.0" ]]; then
 "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" 'platforms;android-37.0' 'build-tools;37.0.0' >/dev/null
fi
export QUICK_GUEST=1
bash run.sh
bash assemble-probe.sh
python3 stage.py
