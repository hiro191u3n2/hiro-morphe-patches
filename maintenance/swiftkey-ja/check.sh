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
python3 "$base/cases.py" "$base/holdout.tsv" > cases.tsv
python3 "$base/cases.py" "$base/control.tsv" > control.tsv
python3 "$base/cases.py" "$base/unseen.tsv" > unseen.tsv
wc -l cases.tsv control.tsv unseen.tsv
python3 - <<'PY'
from pathlib import Path
s=[line.split('\t')[4] for f in ['cases.tsv','control.tsv','unseen.tsv'] for line in Path(f).read_text().splitlines() if line.split('\t')[1]=='0']
assert len(s)==len(set(s))==154
PY
unzip -p base.mpp swiftkey/jp5.idx > vocab
mkdir -p overlay dex
javac --release 8 -encoding UTF-8 -cp classes:before.jar -d overlay "$base"/Boost268*.java
jar cf overlay.jar -C overlay .
java -cp r8.jar com.android.tools.r8.D8 --min-api 26 --classpath before.jar --classpath classes --lib "$JAVA_HOME_21_X64" --output dex overlay.jar
java -Xmx6g -cp .:morphe.jar Join
"$JAVA_HOME_17_X64/bin/java" -cp .:apktool.jar Dump1814 result.dex rebuilt
javac --release 8 -encoding UTF-8 -cp overlay:classes:before.jar -d classes "$base"/Suite.java "$base"/CheckPanel.java
java -Xverify:none -Xmx4g -cp classes:overlay:before.jar hiro.swiftkey.Suite control.tsv cases.tsv unseen.tsv
java -Xverify:none -Xmx4g -cp classes:overlay:before.jar hiro.swiftkey.CheckPanel control.tsv cases.tsv unseen.tsv | tee overlay.report
java -Xmx6g -cp 'dex-tools-v2.4/lib/*' com.googlecode.dex2jar.tools.Dex2jarCmd -f -o after.jar result.dex > converted-after.log 2>&1
java -Xverify:none -Xmx4g -cp classes:after.jar hiro.swiftkey.Suite control.tsv cases.tsv unseen.tsv
java -Xverify:none -Xmx4g -cp classes:after.jar hiro.swiftkey.CheckPanel control.tsv cases.tsv unseen.tsv | tee packed.report
diff -u <(grep -v 'warm choose' overlay.report) <(grep -v 'warm choose' packed.report)
echo 'Rebuilt DEX and Java prediction outputs agree on all three sets.'
python3 - <<'PY'
from pathlib import Path
base=Path('original')
new=Path('rebuilt')
a={i.relative_to(base) for i in base.rglob('*.smali')}
b={i.relative_to(new) for i in new.rglob('*.smali')}
assert not a-b
print('new',b-a)
assert all(str(p).startswith('hiro/swiftkey/Boost268') for p in b-a)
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
assert norm(new/delta[0]).decode()==original.replace('Extend266;->alternative(', 'Boost268;->alternative(').replace('{v0, v1, v13, v14, v12}, Lhiro/swiftkey/Recheck266;->choose(', '{v0, v1, v13, v14, v10}, Lhiro/swiftkey/Boost268;->choose(')
PY
python3 "$base/pack.py" | tee pack.log
