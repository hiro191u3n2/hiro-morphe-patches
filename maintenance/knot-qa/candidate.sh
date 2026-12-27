#!/bin/bash
set -euo pipefail
echo '1e3d196cea8336b209e652e6a1a00794f58cee6749b29583e253d641737f5eb3  releases/hiro-bundles/1.0.593/source.zip' | sha256sum -c -
unzip -q releases/hiro-bundles/1.0.593/source.zip -d candidate
cd candidate
q=../maintenance/knot-qa
python3 "$q/apply.py"
cp "$q/LinkCodec.java" host/
cp "$q/ReceiptCodec.java" host/app/hiro/knot/patches/
bash "$q/add.sh"
if [[ ! -f "$ANDROID_HOME/platforms/android-37.0/android.jar" || ! -d "$ANDROID_HOME/build-tools/37.0.0" ]]; then
 "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" 'platforms;android-37.0' 'build-tools;37.0.0' >/dev/null
fi
export QUICK_GUEST=1
bash run.sh
bash assemble-probe.sh
python3 stage.py
