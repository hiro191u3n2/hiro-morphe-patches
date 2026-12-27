set -euo pipefail
cd candidate
q=../maintenance/knot-qa
export PATH="$ANDROID_HOME/platform-tools:$PATH"
bash "$q/boot.sh"
cd ..
unzip -q releases/hiro-bundles/1.0.596/source.zip -d baseline
cd baseline
mkdir -p qa
cp -r ../candidate/apiClasses .
for f in deps morphe.jar android.jar compiled bin original.apk knot.jar;do ln -s ../candidate/$f "$f";done
ln -s ../candidate/old.mpp Hiro_Morphe_Patches_v1.0.596.mpp
QUICK_GUEST=1 bash apply.sh original.apk
cp "$q"/{Perf597,AuditProbe}.java probe/
sed -i '/^keytool /d' assemble-probe.sh
bash assemble-probe.sh
for d in baseline candidate;do
  cd "../$d"
  sed -i 's/^suites=.*/suites=(Perf)/' audit.sh
done
for d in baseline candidate candidate baseline;do
  cd "../$d"
  adb install --no-incremental -t -g probe.apk
  bash audit.sh "$d" 597
  grep 'KnotAudit: PASS Perf' "$d-Perf.log"
  adb uninstall dev.hiro.dottest
done
cd ../candidate
curl -fsSL --retry 3 https://github.com/2b-zipper/Knot/releases/download/v3.3.1/Knot-v3.3.1.apk -o stable.apk
echo 'e625a6f7888f0251389b381b6294d1cb9379f0b9d8ee6966db57b82dee00b899  stable.apk'|sha256sum -c -
mv qa beta-qa
mkdir qa
QUICK_GUEST=1 bash apply.sh stable.apk
rm -rf probe-bin probe-dex test-unsigned.apk
sed -i '/^keytool /d' assemble-probe.sh
bash assemble-probe.sh
adb install --no-incremental -t -g probe.apk
sed -i 's/^suites=.*/suites=(Scroll List Stock Boundary)/' audit.sh
bash audit.sh retained 1883
