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
cat "$base"/{control,holdout,unseen}.tsv > development.tsv
python3 "$base"/cases269.py development.tsv input.txt gold.tsv
python3 "$base"/corpus270.py --sample 10000 --exclude development.tsv "$base"/confirm.tsv "$base"/blind.tsv
python3 "$base"/build270.py
cp "$base/zero.template" Boost270Weights.java
javac --release 8 -cp classes:before.jar -d classes "$base"/{Driver,Trial,Collect,Boost270}.java Boost270{Weights,Data}.java
jvm(){ java -Xverify:none -Xmx3g -cp classes:before.jar "hiro.swiftkey.$@"; }
head -2000 train.keys > sample.keys
head -2000 train.ref > sample.ref
time jvm Collect sample.keys sample.menus
python3 "$base"/learn270.py fit sample
python3 "$base"/learn270.py combine sample.json
javac --release 8 -cp classes:before.jar -d classes "$base"/{Trial,Shadow,Boost270}.java Boost270Weights.java
jvm Shadow input.txt
cp s3.tsv full.tsv
python3 "$base"/score269.py gold.tsv s0.tsv s1.tsv s2.tsv s3.tsv
python3 - <<'PY'
from pathlib import Path
def read(f):return [l.split('\t') for l in Path(f).read_text().splitlines()]
loss=0
for (_,j,raw,t,_),(_, *a),(__,*b) in zip(read("gold.tsv"), read("s0.tsv"), read("s3.tsv"),strict=True):
 if a[:1]!=b[:1] and t in a[:1]+b[:1]:
    print("WIN" if t in b[:1] else "LOSS",j,raw,a[0],b[0])
 if not set(a)<=set(b):loss+=1
print('Lost menu items in',loss,'examples')
PY
mkdir -p overlay dex
javac --release 8 -encoding UTF-8 -cp classes:before.jar -d overlay "$base"/Boost270.java Boost270Data.java Boost270Weights.java
jar cf overlay.jar -C overlay .
java -cp r8.jar com.android.tools.r8.D8 --min-api 26 --classpath before.jar --classpath classes --lib "$JAVA_HOME_21_X64" --output dex overlay.jar
java -Xmx6g -cp .:morphe.jar Join
"$JAVA_HOME_17_X64/bin/java" -cp .:apktool.jar Dump1814 result.dex rebuilt
java -Xmx6g -cp 'dex-tools-v2.4/lib/*' com.googlecode.dex2jar.tools.Dex2jarCmd -f -o after.jar result.dex > converted-after.log 2>&1
mkdir -p replay
javac --release 8 -Xlint:-options -cp after.jar:classes -d replay "$base"/Trial.java
java -Xverify:none -Xmx4g -cp replay:after.jar:classes hiro.swiftkey.Trial input.txt replay.tsv
cmp full.tsv replay.tsv
echo 'DEX replay identical on development inputs'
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
assert delta==[Path('hiro/swiftkey/Panel263.smali')]
original=norm(base/delta[0]).decode()
assert norm(new/delta[0]).decode()==original.replace('Boost269;->alternative(', 'Boost270;->alternative(').replace('Boost269;->choose(', 'Boost270;->choose(')
PY
