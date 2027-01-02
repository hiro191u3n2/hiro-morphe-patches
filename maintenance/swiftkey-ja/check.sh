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
javac --release 8 -cp classes:before.jar -d classes "$base"/Driver.java
java -Xverify:none -Xmx4g -cp classes:before.jar hiro.swiftkey.Driver input.txt old.tsv
python3 - <<'PY'
from pathlib import Path
import collections
c=collections.Counter()
n=collections.Counter()
for row,p in zip(Path("gold.tsv").read_text().splitlines(),Path("old.tsv").read_text().splitlines()):
 id,j,x,t,full=row.split('\t')
 raw,count,*y=p.split('\t')
 words=[s.split(':')[0] for s in y]
 if t in words[:1]:continue
 k='absent' if t not in words else 'low'
 n[j,k,len(y)-int(count)]+=1
 c[j,k]+=1
 if c[j,k]<5: print('DEV',j,k,x,t,count,' '.join(y[:5]))
print("ADDED",n)
PY
cd original/hiro/swiftkey
for f in Recover262 Menu262 Boost268; do grep -oE 'Lhiro/swiftkey/[^; ]+;->[^(: ]+' "$f.smali" | grep -v "/$f;" | sort -u; done
sed -n '/^\.method static accept(/,/^\.end method/p' Menu262.smali | grep -vE '^\s*(\.line|\.local|\.end local|\.restart|$)'
