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
javac --release 8 -cp classes:before.jar -d classes "$base"/{Trial,Contracts,Bench}.java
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
panel=Path("hiro/swiftkey/Panel263.smali")
old_call=b'invoke-static {v0, v13, v14, v8}, Lhiro/swiftkey/Boost270;->alternative(Lhiro/swiftkey/Flow263;Ljava/util/List;Ljava/lang/String;I)Ljava/lang/String;'
new_call=old_call.replace(b'v8}',b'v8, v10}').replace(b'String;I)',b'String;ILjava/lang/String;)')
assert norm(base/panel).count(old_call)==1
assert norm(base/panel).replace(old_call,new_call)==norm(new/panel)
assert panel in delta and all(p==panel or str(p).startswith(("hiro/swiftkey/Boost270$","hiro/swiftkey/Boost270.smali")) for p in delta)
print('UNCHANGED',len(a)-len(delta),'classes including model and personal store. Panel263 only supplies existing v10 to alternative.')
PY
sha256sum result.dex "$base"/Boost270.java
javac --release 8 -cp classes:after.jar -d classes "$base"/Timing.java
head -32 "$base"/control.tsv > bench.tsv
python3 "$base"/cases269.py bench.tsv bench.keys bench.gold
n=0
for variant in after before before after before after after before;do
  java -Xverify:none -Xmx3g -cp "classes:$variant.jar" hiro.swiftkey.Timing "$variant-$n"
  n=$((n+1))
done
