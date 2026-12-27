#!/bin/bash
set -euo pipefail
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/build-tools/37.0.0:$PATH"
export JAVA_TOOL_OPTIONS="-XX:ActiveProcessorCount=2 -Xmx1400m"
mkdir -p saved-dex
unzip -oq test-unsigned.apk 'classes*.dex' -d saved-dex
for d in saved-dex/*.dex;do dexdump "$d" | grep 'Class descriptor' > "$d.txt";done
for variant in expiry visit ordering route retry codec metadata;do
 case "$variant" in
    expiry) name=ReceiptRetention;part=extra/read_time;why="zone and millisecond boundary";;
    visit) name=RoomRecipient;part=runtime;why="mutated chatId";;
    ordering) name=DotStore;part=runtime;why="latest incoming INTEGER";;
    metadata) name=DotStore;part=runtime;why="metadata write barrier";;
    codec) name=ReceiptRetention;part=extra/read_time;why="binary timestamp";;
    retry) name=DotRows;part=runtime;why="partial retry scheduled";;
    route) name=ChatDots;part=runtime;why="route mismatch";;
 esac
 d=mutants/$variant
 mkdir -p "$d/bin" "$d/output"
 match=$(grep -l "Lapp/zipper/knot/$name;" saved-dex/*.txt)
 test $(echo "$match"|wc -l) = 1
 old=${match%.txt}
 python3 - "$variant" "$part/app/zipper/knot/$name.java" "$d/$name.java" <<'PY'
from pathlib import Path
import sys
v,src,dst=sys.argv[1:]
changes={'expiry':('if (timestamp <= now - WINDOW)','if (timestamp < now - WINDOW)'),
'visit':('if(!TextUtils.equals(displayedId,chatId(room))||','if(now!=displayedIntent && !TextUtils.equals(displayedId,chatId(room))||'),
'ordering':('ORDER BY time_ms DESC,local_id DESC','ORDER BY raw_time DESC,local_id DESC'),
'metadata':('while(c.moveToNext())names.add(c.getString(1));','while(c.moveToNext())names.add(c.getString(1));}catch(android.database.sqlite.SQLiteException lost){return Collections.emptySet();'),
'codec':('reader.put("tMs",time);','reader.put("tMs",time/1000*1000);'),
'retry':('if(!complete&&initialComplete){','if(account==null&&initialComplete){'),
'route':('if(requested!=null&&!requested.equals(value))return null;','if(false)return null;')}
a,b=changes[v]
t=Path(src).read_text()
assert t.count(a)==1
Path(dst).write_text(t.replace(a,b))
PY
 javac -proc:none -g:none -source 11 -target 11 -cp "compiled:apiClasses:knot.jar:android.jar:deps/*" -d "$d/bin" "$d/$name.java"
 d8 --min-api 26 --release --lib android.jar --classpath compiled --classpath knot.jar --classpath apiClasses --output "$d/output" $(find "$d/bin" -name '*.class'|sort)
 java -cp bin:morphe.jar Merge "$old" "$d/output/classes.dex" "$d/new.dex" > "$d/replace.log"
 python3 - "$old" "$d" <<'PY'
import zipfile,sys,pathlib
old,d=map(pathlib.Path,sys.argv[1:])
with zipfile.ZipFile('test-unsigned.apk') as z,zipfile.ZipFile(d/'test.apk','w') as out:
 for n in z.namelist():
  out.writestr(n,(d/'new.dex').read_bytes() if n==old.name else z.read(n))
PY
 zipalign -f 4 "$d/test.apk" "$d/aligned.apk"
 apksigner sign --ks "$RUNNER_TEMP/guest-test-only.jks" --ks-pass pass:android --out "$d/signed.apk" "$d/aligned.apk"
 adb shell input keyevent KEYCODE_HOME
 adb uninstall dev.hiro.dottest
 adb install --no-incremental -t -g "$d/signed.apk"
 adb shell am force-stop dev.hiro.dottest
 adb logcat -c
 adb shell am start -W -f 0x10008000 -n dev.hiro.dottest/app.zipper.knot.AuditProbe --ez legacy false --es suite Boundary --ei seed 8191
 probe_pid=$(adb shell pidof -s dev.hiro.dottest|tr -d '\r');test -n "$probe_pid"
 for i in $(seq 1 60);do
  sleep .4
  adb logcat -d --pid="$probe_pid" -s KnotAudit:I AndroidRuntime:E > "$d/observed.log"
  if grep -Eq 'KnotAudit: (PASS|FAIL)|FATAL EXCEPTION' "$d/observed.log";then break;fi
 done
 grep -F "MISSED $why" "$d/observed.log" || { tail -30 "$d/observed.log";exit 1; }
 grep 'KnotAudit: FAIL' "$d/observed.log"
 echo "DETECTED $variant"
done
adb uninstall dev.hiro.dottest
adb install --no-incremental -t -g probe.apk
sha256sum probe.apk
