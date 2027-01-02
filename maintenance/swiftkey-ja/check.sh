set -euo pipefail
root="$PWD/../../releases/swiftkey1833-345/src/runtime"
base=$PWD
tmp="$1"
cd "$tmp"
export PATH="$JAVA_HOME_21_X64/bin:$PATH"
curl -fLsS --retry 3 -o tools.zip https://github.com/pxb1988/dex2jar/releases/download/v2.4/dex-tools-v2.4.zip
echo "ee7c45eb3c1d2474a6145d8d447e651a736a22d9664b6d3d3be5a5a817dda23a  tools.zip" | sha256sum -c -
unzip -qo tools.zip
cp -R "$root/stubs" stubs
cp -R "$root/tests/ranking_stubs/android" stubs/
cp -R "$root/tests/space_stubs/." stubs/
rm -rf stubs/hiro
mkdir -p classes
java -Xmx6g -cp 'dex-tools-v2.4/lib/*' com.googlecode.dex2jar.tools.Dex2jarCmd -f -o before.jar baseline.dex > convert.log 2>&1 &
d2j=$!

curl -fLsS --retry 3 -o morphe.jar https://github.com/MorpheApp/morphe-desktop/releases/download/v1.17.0-dev.6/morphe-desktop-1.17.0-dev.6-all.jar
echo "b98ca01f1eaac8ea66a8c44a0555a08a9d200e8847dcc200723e5574b8d67c58  morphe.jar" | sha256sum -c -
curl -fLsS --retry 3 -o r8.jar https://storage.googleapis.com/r8-releases/raw/8.7.18/r8.jar
echo "badba8e0fd96dc9f41f53a0686f20fc08f1172a9816461fec13b6635b7c883fa  r8.jar" | sha256sum -c -
export PATH="$JAVA_HOME_21_X64/bin:$PATH"
javac -cp morphe.jar "$base/Join.java" -d .
sed -i 's/interface b {/interface b { default String getPredictionInput(){return subrequest().k;} default String getCorrectionSpanReplacementText(){return getUserFacingText();}/' stubs/m40/b.java
wait "$d2j"
head -c 800 convert.log
javac --release 8 -cp before.jar -d classes $(find stubs -name '*.java')
unzip -p base.mpp swiftkey/jp5.idx > vocab
mkdir -p overlay dex
javac --release 8 -cp classes:before.jar -d classes "$base"/{Trial,Audit,Contracts,Bench}.java
javac --release 8 -cp classes:before.jar -d overlay "$base"/Boost270.java
jar cf overlay.jar -C overlay .
java -cp r8.jar com.android.tools.r8.D8 --min-api 26 --classpath before.jar --classpath classes --lib "$JAVA_HOME_21_X64" --output dex overlay.jar
java -Xmx6g -cp .:morphe.jar Join
"$JAVA_HOME_17_X64/bin/java" -cp .:apktool.jar Dump1814 result.dex rebuilt
java -Xmx6g -cp 'dex-tools-v2.4/lib/*' com.googlecode.dex2jar.tools.Dex2jarCmd -f -o after.jar result.dex > converted-after.log 2>&1
python3 - <<'PY'
from pathlib import Path
base=Path('original')
new=Path('rebuilt')
a={i.relative_to(base) for i in base.rglob('*.smali')}
b={i.relative_to(new) for i in new.rglob('*.smali')}
assert not a-b
print('new',b-a)
assert all(str(p).startswith('hiro/swiftkey/Boost270') for p in b-a)
import difflib
def norm(p):
    import re
    s=p.read_bytes().replace(b"const-string/jumbo ",b"const-string ")
    s=re.sub(rb'(?m)^([ ]+-?0x[a-f0-9]+L?) +# [-0-9.E+f]+$',rb'\1',s)
    return re.sub(rb'(?m)^    nop\n\n(?=    :(?:array|pswitch_data|sswitch_data)_)',b'',s)
delta=[p for p in a if norm(base/p)!=norm(new/p)]
for name in sorted(delta)[:7]:
    print(name)
    print("\n".join(str(line)[:105] for line in difflib.unified_diff(norm(base/name).decode().splitlines(),norm(new/name).decode().splitlines(),n=0) if line[:1] in "+-")[:370])
print('modified',len(delta),delta[:12])
assert delta and all(str(p).startswith(("hiro/swiftkey/Boost270$","hiro/swiftkey/Boost270.smali")) for p in delta)
print('UNCHANGED',len(a)-len(delta),'classes including Panel263, model and personal store')
PY
sha256sum result.dex
java -Xverify:none -cp classes:after.jar hiro.swiftkey.Audit require
java -Xverify:none -cp classes:after.jar hiro.swiftkey.Contracts
# Isolated mutants never enter the overlay, class path or package.
python3 - "$base" <<'PY'
from pathlib import Path
import sys
src=(Path(sys.argv[1])/'Boost270.java').read_text()
for ident,left,right in [
  ('station','pos+from.length()','pos+1'),
  ('compound','if(!inflected(s,pos+group[1].length(),KIND[i]))continue;','if(false)continue;'),
  ('cancel-rewrite','Thread.currentThread().isInterrupted()','false'),
  ('stale-rewrite','&&f.raw.equals(request.k)',''),
]:
    assert left in src
    v=src.replace(left,right)
    if ident=='stale-rewrite': v=v.replace('!raw.equals(request.k)||','')
    p=Path('mut')/ident;p.mkdir(parents=True,exist_ok=True)
    (p/'Boost270.java').write_text(v)
PY
for tag in station compound cancel-rewrite stale-rewrite;do
  d=mut/$tag
  javac --release 8 -nowarn -cp classes:before.jar -d "$d" "$d/Boost270.java"
  if java -Xverify:none -cp "$d":classes:before.jar hiro.swiftkey.Audit require > "$d/run.txt" 2>&1;then echo "mutant survived $tag"; exit 1;fi
  grep "^CHECK $tag FAIL" "$d/run.txt"
  echo "KILLED $tag"
done
(
set +e
cp base.mpp bundle.jar
mkdir extra
javac -proc:none -cp bundle.jar:morphe.jar -d extra "$base"/{PrivacyGuardTest,ManifestTest}.java
java -cp extra:bundle.jar:morphe.jar PrivacyGuardTest fixtures
java -cp extra:bundle.jar:morphe.jar app.hiro.swiftkeyqueue.patches.ManifestTest
r="$base/../../releases/swiftkey1823-306/src/tests"
mkdir jp
javac --release 8 -cp after.jar:classes -d jp $(find "$r/japanese_start_stubs" "$r/japanese_start_host" -name '*.java')
java -Xverify:none -cp jp:after.jar:classes JapaneseStartHostTest

javap -p -c -cp bundle.jar app.hiro.swiftkeyqueue.patches.LockFreeQueuePatch | sed -n '/static void apply/,/static {}/p' | tail -75
for f in 'LineEnterGesture up' 'SpaceConversion confirmLatin' 'TapKana read'; do set -- $f;sed -n "/^\.method .* $2(/,/^\.end method/p" "rebuilt/hiro/swiftkey/$1.smali" | grep -vE '^\s*(\.line|\.local|\.end local|\.restart|$)'| tail -73;done
)
cat "$base"/{control,holdout,unseen}.tsv > dev.tsv
awk 'NF{print}' "$base"/{sealed270,replicate270}.tsv > previous.tsv
for phase in extra71 dev blind confirm previous; do
  file="$base/$phase.tsv"
  if test -e "$phase.tsv";then file="$phase.tsv";fi
  python3 "$base"/cases269.py "$file" "$phase.keys" "$phase.gold"
  java -Xverify:none -Xmx3g -cp classes:before.jar hiro.swiftkey.Trial "$phase.keys" "$phase.old"
  java -Xverify:none -Xmx3g -cp classes:after.jar hiro.swiftkey.Trial "$phase.keys" "$phase.new"
  python3 "$base"/score269.py "$phase.gold" "$phase.old" "$phase.new"
done
python3 "$base"/guard.py
for cp in before after;do
  java -Xverify:none -Xmx3g -cp "classes:$cp.jar" hiro.swiftkey.Trial guard.keys "$cp.guard"
done
python3 "$base"/guard.py before.guard after.guard
