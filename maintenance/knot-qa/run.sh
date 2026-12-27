#!/usr/bin/env bash
set -euo pipefail
export LC_ALL=C.UTF-8
get() {
  echo "Loading $2"
  curl -fsSL --retry 3 --retry-all-errors --retry-delay 2 --max-time 120 "$1" -o "$2"
}
get https://github.com/2b-zipper/Knot/releases/download/v3.4.0-beta1/Knot-v3.4.0-beta1.apk original.apk
get https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-v1.0.595/Hiro_Morphe_Patches_v1.0.595.mpp old.mpp
sha256sum -c <<'EOF'
79083471fd4263c5912cef8a16e1cbef425d73d651cece4438a87bcb98680bf0  original.apk
c9ca7ef60929f010c4c4303309f14b9e8a269d64f0cafe3c228811fb3dff7f31  old.mpp
EOF
get https://github.com/MorpheApp/morphe-desktop/releases/download/v2.8.0/morphe-desktop-2.8.0-all.jar morphe.jar
echo "75553a93e8fe8e12032a0e0ce1129191a8acd6e8198362e43dc2611214e5ead0  morphe.jar" | sha256sum -c -
export BT="$ANDROID_HOME/build-tools/37.0.0"
ln -s "$ANDROID_HOME/platforms/android-37.0/android.jar" android.jar
sudo apt-get -qq -o Acquire::Retries=3 -o Dir::Etc::sourcelist=/etc/apt/sources.list.d/ubuntu.sources -o Dir::Etc::sourceparts=- update > /dev/null
sudo apt-get -qq install -y enjarify libpulse0 libgl1 libegl1 libvulkan1 libxkbcommon-x11-0 libxcb-cursor0 libnss3 >/dev/null
export ENJARIFY_PYTHON=/usr/bin/python3
if [[ ! -s knot.jar ]]; then
enjarify original.apk -o knot.jar >enjarify.log 2>&1 || { tail -20 enjarify.log; exit 1; }
tail -4 enjarify.log
fi
test -d api || cp -r ../knot-green/api .
test -f tools/LinkTest.java || cp ../knot-green/tools/{LinkTest,BundleCatalog}.java tools/
test -f bundle_badges.py || test ! -f ../knot-green/bundle_badges.py || cp ../knot-green/bundle_badges.py .
mkdir -p deps
for part in call_audio fixed_talk_order end_call_shortcut; do
  unzip -p old.mpp "extensions/knot_$part.mpe" > "deps/$part.dex"
  enjarify "deps/$part.dex" -o "deps/$part.jar" > "deps/$part.txt" 2>&1 || { tail "deps/$part.txt"; exit 1; }
  tail -2 "deps/$part.txt"
done
bash build.sh
wc -c delta.zst
bash apply.sh original.apk
head -n 1 qa/*.links
