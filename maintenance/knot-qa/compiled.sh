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
for d in candidate baseline baseline candidate;do
  cd "../$d"
  adb install --no-incremental -t -g probe.apk
  adb shell cmd package compile -f -m speed dev.hiro.dottest | tee compiled.txt
  grep -F Success compiled.txt
  bash audit.sh "$d" 597
  grep 'KnotAudit: PASS Perf' "$d-Perf.log"
  adb uninstall dev.hiro.dottest
done
