#!/bin/bash
set -euo pipefail
q=$PWD/maintenance/knot-qa
export PATH="$ANDROID_HOME/platform-tools:$PATH"
cd candidate
echo '177df5700f6a3e7bf31c3b3b76ddd17838442d0dba74c32fc0f49d34ba8ef36e  Hiro_Morphe_Patches_v1.0.594.mpp' | sha256sum -c -
bash "$q/boot.sh"
javac -proc:none -cp morphe.jar -d bin "$q/TargetCheck.java"
sed -i 's/adb install -t/adb install -r -t/;s/adb logcat -d -s/adb logcat -d -s/' verify-probe.sh
# AndroidRuntime also reports unrelated system processes. Always require the
# app's own final success record and keep a process-specific crash log.
python3 - <<'PY'
from pathlib import Path
for path in ('audit.sh','verify-probe.sh'):
 p=Path(path)
 t=p.read_text().replace('adb logcat -d -s','adb logcat -d --pid="$probe_pid" -s')
 t='\n'.join(l+('\n probe_pid=$(adb shell pidof -s dev.hiro.dottest | tr -d "\\r"); test -n "$probe_pid"' if 'am start -W' in l else '') for l in t.splitlines())+'\n'
 p.write_text(t)
PY
sha256sum probe.apk > probe.check
for phase in normal fault stress fresh;do
 case "$phase" in
  normal) seed=20813;;
  fault) seed=371103; adb shell cmd uimode night yes; adb shell settings put system font_scale 1.3
     adb shell am force-stop dev.hiro.dottest
     adb shell input keyevent 223
     sleep 2; adb shell input keyevent 224; adb shell wm dismiss-keyguard;;
  stress) seed=465143;adb shell cmd uimode night no;adb shell settings put system font_scale 1.0
     adb shell wm density 420; sleep 2;;
  fresh) seed=998821; adb uninstall dev.hiro.dottest; adb shell wm density reset
     adb shell settings put system font_scale 1.1; sleep 2;;
 esac
 echo "ROUND $phase seed=$seed"
 sha256sum -c probe.check
 java -Xverify:all -cp bin:morphe.jar TargetCheck Hiro_Morphe_Patches_v1.0.594.mpp "$seed" > "$phase.tsv"
 tail -n1 "$phase.tsv"
 bash verify-probe.sh
 bash audit.sh "$phase" "$seed"
 if [[ "$phase" = stress ]]; then
   for i in 1 2 3;do bash audit.sh "burst$i" "$((seed+i*65537))";done
 fi
 echo "ROUND_OK $phase $seed"
done
sha256sum probe.apk
