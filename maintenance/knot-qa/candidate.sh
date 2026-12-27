#!/bin/bash
set -euo pipefail
echo 'dc6d7d8e5bbfe9862efb2bff49ace805d534f175eec9a7d8d2ba1e8eee3af3c3  releases/hiro-bundles/1.0.594/source.zip' | sha256sum -c -
unzip -q releases/hiro-bundles/1.0.594/source.zip -d candidate
cd candidate
q=../maintenance/knot-qa
python3 "$q/apply.py"
bash "$q/add.sh"
if [[ ! -f "$ANDROID_HOME/platforms/android-37.0/android.jar" || ! -d "$ANDROID_HOME/build-tools/37.0.0" ]]; then
 "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" 'platforms;android-37.0' 'build-tools;37.0.0' >/dev/null
fi
export QUICK_GUEST=1
bash run.sh
bash assemble-probe.sh
python3 stage.py
