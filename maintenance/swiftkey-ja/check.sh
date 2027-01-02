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
python3 "$base"/corpus270.py --sample 1000000 --exclude development.tsv "$base"/confirm.tsv "$base"/blind.tsv
echo '3d3970d875a9d7a3cc04dd547b0664c56a615c963c740e5ad295bcf2211462e4  million.ref' | sha256sum -c -
python3 "$base"/build270.py
python3 - "$base" <<'PY'
from pathlib import Path
import json,sys
parts=json.loads((Path(sys.argv[1])/'groupwise.json').read_text())
assert len(parts)==40 and all(t['n']+t['skipped']==25000 and len(t['W'])==35 for t in parts)
for i,p in enumerate(parts):Path(f'part{i}.json').write_text(json.dumps(p))
PY
python3 "$base"/learn270.py combine part*.json
sha256sum Boost270Data.java Boost270Weights.java "$base"/Boost270.java
javac --release 8 -cp classes:before.jar -d classes "$base"/{Driver,Trial,Boost270,Shadow,Contracts}.java Boost270{Weights,Data}.java
jvm(){ java -Xverify:none -Xmx3g -cp classes:before.jar "hiro.swiftkey.$@"; }
jvm Contracts || contract=$?
jvm Shadow input.txt
cp s0.tsv old.tsv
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

python3 "$base"/guard.py
jvm Driver guard.keys previous.guard
jvm Trial guard.keys next.guard
python3 "$base"/guard.py previous.guard next.guard
for phase in blind prior; do
  source="$base"/blind.tsv
  if test "$phase" = prior; then source="$base"/confirm.tsv; fi
  python3 "$base"/cases269.py "$source" "$phase.keys" "$phase.gold"
  jvm Driver "$phase.keys" "baseline.$phase"
  jvm Trial "$phase.keys" "built.$phase"
  python3 "$base"/score269.py "$phase.gold" "baseline.$phase" "built.$phase"
  python3 - "$phase" <<'PY'
import sys
from pathlib import Path
name=sys.argv[1]
def rows(f):
    for line in Path(f).read_text().splitlines():yield line.split('\t')
for (_,j,raw,t,_),(__,*a),(___,*b) in zip(rows(name+'.gold'),rows('baseline.'+name),rows('built.'+name),strict=True):
    if a[:1]!=b[:1] and t in a[:1]+b[:1]:
        print("WIN" if t in b[:1] else "LOSS",name,j,raw,a[0],b[0])
PY
done
exit "${contract:-0}"
