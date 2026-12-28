#!/usr/bin/env bash
set -euo pipefail
export LC_ALL=C.UTF-8
get() {
  echo "Loading $2"
  curl -fsSL --retry 3 --retry-all-errors --retry-delay 2 --max-time 120 "$1" -o "$2"
}
get https://github.com/2b-zipper/Knot/releases/download/v3.4.0-beta2/Knot-v3.4.0-beta2.apk original.apk
get https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-v1.0.599/Hiro_Morphe_Patches_v1.0.599.mpp old.mpp
sha256sum -c <<'EOF'
52920022ac2a5d83965332b90626ab92a9fbbbe1b2605b21d58e31c431e4ffcd  original.apk
b4e7c643e0676e1d17250555c225113e1bb280426304547fa5fd7dc0e587efbb  old.mpp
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
m=Hiro_Morphe_Patches_v1.0.600.mpp
zstd -d --long=26 --patch-from=old.mpp beta2.zst -o "$m"
echo "496920e278217164a8bce634ef9cb2415bc939f2248df801571430a78741f3e4  $m" | sha256sum -c -
cp Verify600.java probe/
sed -i 's/case "Scroll": Scroll.run/case "Scroll": Verify600.run(AuditProbe.this); Scroll.run/' probe/AuditProbe.java
sed '/^emit chat_rows/,$d' build.sh > prepare-beta2.sh
bash prepare-beta2.sh
mkdir -p qa
java -jar morphe.jar patch --validate -p "$m" --unsigned --save-original=OFF -o qa/all.apk -r qa/all.json original.apk
python3 -c 'import json; r=json.load(open("qa/all.json"));assert r["success"] and len(r["appliedPatches"])==20 and not r["failedPatches"]'
java -cp bin:morphe.jar:android.jar LinkTest original.apk qa/all.apk
bash assemble-probe.sh
"$BT/zipalign" -f -P 16 4 qa/all.apk qa/aligned.apk
"$BT/apksigner" sign --ks "$RUNNER_TEMP/guest-test-only.jks" --ks-pass pass:android --out qa/signed.apk qa/aligned.apk
"$BT/apksigner" verify --verbose qa/signed.apk
