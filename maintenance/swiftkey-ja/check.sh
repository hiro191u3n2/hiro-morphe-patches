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
python3 "$base"/synth.py > train.tsv
python3 "$base"/synth.py --lex > lexicon.tsv
python3 "$base"/trainkeys.py
javac --release 8 -cp classes:before.jar -d classes "$base"/Driver.java
jvm(){ java -Xverify:none -Xmx4g -cp classes:before.jar "hiro.swiftkey.$@"; }
jvm Driver train.keys train.rivals
python3 "$base"/fit.py
sha256sum Boost269Model.java "$base"/Boost269.java
# Same input-only harness across source variants.
mkdir -p variant
cp "$base"/Boost269.java "$base"/Trial.java variant/
cp Boost269Model.java variant/
javac --release 8 -cp classes:before.jar -d classes variant/*.java
jvm Driver input.txt old.tsv
jvm Trial input.txt full.tsv
for flag in FORMS REPAIR RANK; do
  mkdir -p "no$flag"
  sed "s/$flag=true/$flag=false/" "$base"/Boost269.java > "no$flag/Boost269.java"
  javac --release 8 -Xlint:-options -cp classes:before.jar -d "no$flag" "no$flag/Boost269.java"
  java -Xverify:none -Xmx4g -cp "no$flag:classes:before.jar" hiro.swiftkey.Trial input.txt "no$flag.tsv"
done
python3 "$base"/score269.py gold.tsv old.tsv noFORMS.tsv noREPAIR.tsv noRANK.tsv full.tsv
python3 - <<'PY'
from pathlib import Path
def load(f):return Path(f).read_text().splitlines()
for kind in ('FORMS','REPAIR','RANK'):
 print('MODULE',kind,'output changed',sum(a!=b for a,b in zip(load('no'+kind+'.tsv'),load('full.tsv'))))
for row,a,b in zip(load('gold.tsv'),load('old.tsv'),load('full.tsv')):
 k,cond,x,y,keys=row.split('\t')
 before=a.split('\t')[1:]
 after=b.split('\t')[1:]
 if before[:1]!=after[:1] and y in before[:1]+after[:1]:
  print("DEV_LOSS" if y in before[:1] else "DEV_WIN",cond,x,before[:1],after[:1])
PY
python3 - <<'PY'
from pathlib import Path
for s in ('train.rivals','full.tsv'):
 print("lines",len(Path(s).read_text().splitlines()))
PY
python3 "$base"/guard.py
jvm Driver guard.keys previous.guard
jvm Trial guard.keys next.guard
python3 "$base"/guard.py previous.guard next.guard
mkdir -p overlay dex
javac --release 8 -encoding UTF-8 -cp classes:before.jar -d overlay "$base"/Boost269.java Boost269Model.java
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
assert all(str(p).startswith('hiro/swiftkey/Boost269') for p in b-a)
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
assert norm(new/delta[0]).decode()==original.replace('Boost268;->alternative(', 'Boost269;->alternative(').replace('Boost268;->choose(', 'Boost269;->choose(')
PY
# Extract score keys only after training, freezing the overlay and DEX replay.
python3 "$base"/cases269.py "$base"/blind.tsv blind.keys blind.gold
python3 - <<'PY'
from pathlib import Path
def rows(file):
    return [r.split('\t') for r in Path(file).read_text().splitlines()]
train=rows("train.ref")
dev=rows("gold.tsv")
test=rows("blind.gold")
sounds={r[2] for r in train}|{r[4] for r in dev}
surfaces={r[3] for r in train+dev}
duplicates={r[0] for r in test if r[4] in sounds or r[3] in surfaces}
seen=set()
for uid,j,x,y,k in test:
 if j=='0':
    if k in seen:duplicates.add(uid)
    seen.add(k)
assert len(test)==1200 and len(duplicates)<=10
print("Removed overlap by source sentence",len(duplicates))
with open('independent.keys','w') as data,open('independent.gold','w') as score:
 for row in test:
    if row[0] in duplicates: continue
    print(row[2],file=data)
    print(*row,sep='\t',file=score)
PY
jvm Driver independent.keys baseline.blind
jvm Trial independent.keys source.blind
java -Xverify:none -Xmx4g -cp replay:after.jar:classes hiro.swiftkey.Trial independent.keys built.blind
cmp source.blind built.blind
echo 'DEX replay identical on independent inputs'
python3 "$base"/score269.py independent.gold baseline.blind built.blind
# Extract score keys only after training, freezing the overlay and DEX replay.
python3 "$base"/cases269.py "$base"/confirm.tsv confirm.keys confirm.gold
python3 - <<'PY'
from pathlib import Path
def rows(file):
    return [r.split('\t') for r in Path(file).read_text().splitlines()]
train=rows("train.ref")
dev=rows("gold.tsv")+rows("blind.gold")
test=rows("confirm.gold")
sounds={r[2] for r in train}|{r[4] for r in dev}
surfaces={r[3] for r in train+dev}
duplicates={r[0] for r in test if r[4] in sounds or r[3] in surfaces}
seen=set()
for uid,j,x,y,k in test:
 if j=='0':
    if k in seen:duplicates.add(uid)
    seen.add(k)
assert len(test)==1200 and len(duplicates)<=10
print("Removed overlap by source sentence",len(duplicates))
with open('confirmset.keys','w') as data,open('confirmset.gold','w') as score:
 for row in test:
    if row[0] in duplicates: continue
    print(row[2],file=data)
    print(*row,sep='\t',file=score)
PY
jvm Driver confirmset.keys baseline.confirm
jvm Trial confirmset.keys source.confirm
java -Xverify:none -Xmx4g -cp replay:after.jar:classes hiro.swiftkey.Trial confirmset.keys built.confirm
cmp source.confirm built.confirm
echo 'DEX replay identical on sealed confirmation'
python3 "$base"/score269.py confirmset.gold baseline.confirm built.confirm
python3 "$base"/gate.py
python3 "$base/pack.py" | tee pack.log

