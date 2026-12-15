#!/usr/bin/env bash
set -euo pipefail
mpp=$(realpath "$1")
apk=$(realpath "$2")
dst=$(realpath -m "$3")
mode=${4:-all}
mkdir -p "$dst"
cd "$dst"
mapfile -t all < <(unzip -p "$mpp" META-INF/hiro-publication/manager-catalog.tsv | awk -F '\t' '$1=="app.zipper.knot"{print $3}')
test "${#all[@]}" = 13
export HOME="$dst" TMPDIR="$dst"
test ! -e "$dst/desktop.jar"
ln "$CLI" "$dst/desktop.jar" 2>/dev/null || cp "$CLI" "$dst/desktop.jar"
trap 'rm -f -- "$dst/desktop.jar"' EXIT
cmd=(java -Duser.home="$dst" -XX:ActiveProcessorCount=2 -Xmx768m -Djava.io.tmpdir="$dst" -jar "$dst/desktop.jar" patch --unsigned --exclusive --validate -t "$dst/tmp" -r "$dst/report.json" -o "$dst/out.apk" -p "$mpp")
for item in "${all[@]}"; do
    if [[ $mode == solo && $item != "通話の送受話音量・声の補正を調整" ]];then continue;fi
    cmd+=(-e "$item")
done
"${cmd[@]}" "$apk" > "$dst/log" 2>&1 || { tail -40 "$dst/log"; exit 1; }
tail -16 "$dst/log"
test -s "$dst/out.apk"
python3 - "$mode" <<'PY'
import json,zipfile,sys
r=json.load(open('report.json'))
assert r['success'] and not r['failedPatches']
assert r['packageName']=='app.zipper.knot' and r['packageVersion'] in ('3.3.0','3.2.0')
assert [x['step'] for x in r['stepResults'] if x['success']]==['PATCHING','REBUILDING']
assert len(r['appliedPatches'])==(1 if sys.argv[1]=='solo' else 13)
assert '通話の送受話音量・声の補正を調整' in r['appliedPatches']
with zipfile.ZipFile('out.apk') as z:
 assert z.testzip()==None
 dex=b''.join(z.read(n) for n in z.namelist() if n.endswith('.dex'))
 for cls in ('VoiceStudio','CallAudioBridge','CallAudioOptions','CallAudioPanel','CallAudioSession','VoiceEndpoint','MicNoiseFilter','RnNoise'):
  assert ('Lapp/zipper/knot/'+cls+';').encode() in dex,cls
print('OK',r['packageVersion'],sys.argv[1],len(r['appliedPatches']))
PY
