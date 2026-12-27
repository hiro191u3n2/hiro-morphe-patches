#!/bin/bash
set -euo pipefail
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/build-tools/37.0.0:$PATH"
export JAVA_TOOL_OPTIONS="-XX:ActiveProcessorCount=2 -Xmx1400m"
mkdir -p saved-dex
unzip -oq test-unsigned.apk 'classes*.dex' -d saved-dex
for d in saved-dex/*.dex;do dexdump "$d" | grep 'Class descriptor' > "$d.txt";done
for variant in expiry visit ordering route retry codec metadata rebind handoff idle late write preset drag ended redial wide label marktype backdot backmark ownerui holdvol notif aircut gate dbtext markclock timer brokenkey receiptmax;do
 suite=Boundary
 case "$variant" in
    backdot) name=DotRows;part=runtime;why="second window dot";suite=Handoff;;
    backmark) name=MarkRows;part=runtime;why="second window mark";suite=Handoff;;
    ownerui) name=DotStore;part=runtime;why="stale UI delivery";suite=Handoff;;
    holdvol) name=CallAudioSession;part=extra/call_audio;why="interrupted volume";suite=Handoff;;
    notif) name=CalendarHint;part=runtime;why="trailing event";suite=Handoff;;
    aircut) name=CallAudioPanel;part=extra/call_audio;why="air threshold";suite=Handoff;;
    gate) name=MarkState;part=runtime;why="restart fence";suite=Handoff;;
    dbtext) name=DotStore;part=runtime;why="contact official TEXT";suite=Handoff;;
    markclock) name=MarkState;part=runtime;why="repair mark clock";suite=Handoff;;
    timer) name=DotStore;part=runtime;why="deadline overflow";suite=Handoff;;
    brokenkey) name=ShortcutRegistration;part=extra/end_call_shortcut;why="shortcut recovery true";suite=Handoff;;
    receiptmax) name=ReceiptRetention;part=extra/read_time;why="future receipt";suite=Handoff;;
    rebind) name=ChatRows;part=runtime;why="resume dot person";suite=Handoff;;
    handoff) name=MarkRows;part=runtime;why="await owner";suite=Handoff;;
    idle) name=MarkRows;part=runtime;why="unmarked idle";suite=Handoff;;
    late) name=DotRows;part=runtime;why="overlap retry";suite=Handoff;;
    write) name=DotStore;part=runtime;why="owner write";suite=Handoff;;
    preset) name=CallProfile;part=extra/call_audio;why="restore mode";suite=Handoff;;
    drag) name=CallAudioPanel;part=extra/call_audio;why="gesture route";suite=Handoff;;
    marktype) name=MarkState;part=runtime;why="mark repair";suite=Handoff;;
    wide) name=ChatRows;part=runtime;why="nonstandard id";suite=Handoff;;
    label) name=CallProfile;part=extra/call_audio;why="route label";suite=Handoff;;
    redial) name=CallAudioSession;part=extra/call_audio;why="closed panel retry";suite=Handoff;;
    ended) name=VoiceEndpoint;part=extra/call_audio;why="expired status";suite=Handoff;;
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
changes.update({"rebind":["rows.put(ref,direct(id)?id:null);","rows.put(ref,null);"],"handoff":["awaiting=show&&verify;","awaiting=false;"],"idle":["ChatRows.need(1,shown);","ChatRows.need(1,shown||!modern.isEmpty());"],"late":["if(running){retryDue=true;return;}","if(running)return;"],"write":["if(!account.equals(LineDBUtils.getMyMid()))throw new OperationCanceledException();","if(false)throw new OperationCanceledException();"],"preset":["rxFlags=readInt(key(prefix+\"rxFlags\"),rxFlags)","rxFlags=readInt(key(prefix+\"rxFlags\"),0)"],"drag":["tracking&&dragRoute!=profile.routeGeneration","false"],"ended":["return used&&stamp!=0&&now-stamp<1_500_000_000L;","return used;"]})
changes['redial']=('if(alive&&!retryPending){','if(alive&&!retryPending&&retryDelay==400){')
changes['wide']=("id.charAt(i)>127||Character.digit","Character.digit")
changes['label']=("if(name!=null&&!name.isEmpty())routeName=name;","if(name==null)routeName=name;")
changes['marktype']=("long prior=savedTime(p,mid);","long prior=p.getLong(mid,0);")
changes['backdot']=('if(!saved.isEmpty()&&ChatRows.rebindPaused','if(!ChatDots.live&&!saved.isEmpty()&&ChatRows.rebindPaused')
changes['backmark']=('if(!saved.isEmpty()&&ChatRows.rebindPaused','if(!ContactMarks.live&&!saved.isEmpty()&&ChatRows.rebindPaused')
changes['ownerui']=('if(!account.equals(current)){','if(false){')
changes['holdvol']=('profile.finishVolume();\n            routeUnknown=true;', 'routeUnknown=true;')
changes['notif']=('if(input.more())return 0;', '')
changes['aircut']=('input.sampleRate>=16000','input.sampleRate>16000')
changes['gate']=('if(switched)e.putBoolean','if(false)e.putBoolean')
changes['dbtext']=('CAST(COALESCE(contact_type,0) AS NUMERIC)','COALESCE(contact_type,0)')
changes['markclock']=('return saved>=-LAST_MILLIS && saved<=LAST_MILLIS?saved:0L;', 'return saved;')
changes['timer']=('||sent>253402300799999L','')
changes['brokenkey']=('String token = savedToken(store);','String token = store.getString(TOKEN, null);')
changes['receiptmax']=(' || stamp > now + WINDOW','')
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
 adb shell am start -W -f 0x10008000 -n dev.hiro.dottest/app.zipper.knot.AuditProbe --ez legacy false --es suite "$suite" --ei seed 17749
 appid=$(adb shell pm list packages -U dev.hiro.dottest | tr -d '\r' | sed -n 's/^package:dev.hiro.dottest uid://p')
 [[ "$appid" =~ ^[0-9]+$ ]]
 for i in $(seq 1 60);do
  sleep .4
  adb logcat -d --uid="$appid" -s KnotAudit:I AndroidRuntime:E > "$d/observed.log"
  if grep -Eq 'KnotAudit: (PASS|FAIL)|FATAL EXCEPTION' "$d/observed.log";then break;fi
 done
 grep -F "MISSED $why" "$d/observed.log" || { tail -30 "$d/observed.log";exit 1; }
 grep 'KnotAudit: FAIL' "$d/observed.log"
 echo "DETECTED $variant"
done
adb uninstall dev.hiro.dottest
adb install --no-incremental -t -g probe.apk
sha256sum probe.apk
