#!/bin/bash
set -eu -o pipefail
echo '1e3d196cea8336b209e652e6a1a00794f58cee6749b29583e253d641737f5eb3  releases/hiro-bundles/1.0.593/source.zip' | sha256sum -c -
unzip -q releases/hiro-bundles/1.0.593/source.zip -d baseline
cd baseline
ls -1
if [[ ! -f "$ANDROID_HOME/platforms/android-37.0/android.jar" || ! -d "$ANDROID_HOME/build-tools/37.0.0" ]]; then
 "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" 'platforms;android-37.0' 'build-tools;37.0.0' >/dev/null
fi
export QUICK_GUEST=1
bash run.sh
m=Hiro_Morphe_Patches_v1.0.593.mpp
curl -fsSL --retry 3 "https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-v1.0.593/$m" -o shipped.mpp
echo '7c1138e6453e73967fdad43f40978ae9ee8d171a212aa56bb8f26ff43fbad440  shipped.mpp' | sha256sum -c -
sha256sum "$m"
cmp "$m" shipped.mpp
