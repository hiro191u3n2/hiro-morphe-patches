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
wc -l cases.tsv control.tsv
unzip -l base.mpp | grep -E "swiftkey/" | head -50 || :
for cls in RankLex Fluency Flow263 Assist262; do
  echo "###$cls"
  grep '^.method ' "original/hiro/swiftkey/$cls.smali" | cut -c1-170 | head -92 || :
done
sed -n '/^\.method build(/,/^.end method/p' original/hiro/swiftkey/Flow263.smali | grep -v '^ dex
javac --release 8 -encoding UTF-8 -cp classes:before.jar -d overlay "$base"/Boost268*.java
jar cf overlay.jar -C overlay .
java -cp r8.jar com.android.tools.r8.D8 --min-api 26 --classpath before.jar --classpath classes --lib "$JAVA_HOME_21_X64" --output dex overlay.jar
java -Xmx6g -cp .:morphe.jar Join
java -cp .:apktool.jar Dump1814 result.dex rebuilt
python3 - <<'PY'
from pathlib import Path
base=Path('original')
new=Path('rebuilt')
a={i.relative_to(base) for i in base.rglob('*.smali')}
b={i.relative_to(new) for i in new.rglob('*.smali')}
assert not a-b
print('new',b-a)
assert all(str(p).startswith('hiro/swiftkey/Boost268') for p in b-a)
delta=[p for p in a if (base/p).read_bytes()!=(new/p).read_bytes()]
print('modified',len(delta),delta[:12])
assert delta==[Path('hiro/swiftkey/Panel263.smali')]
original=(base/delta[0]).read_text()
assert (new/delta[0]).read_text()==original.replace('Extend266;->alternative(', 'Boost268;->alternative(').replace('Recheck266;->choose(','Boost268;->choose(')
PY
javac --release 8 -encoding UTF-8 -cp overlay:classes:before.jar -d classes "$base"/Suite.java
java -Xverify:none -Xmx4g -cp classes:overlay:before.jar hiro.swiftkey.Suite control.tsv cases.tsv
 | head -76 || :
mkdir -p overlay dex
javac --release 8 -encoding UTF-8 -cp classes:before.jar -d overlay "$base"/Boost268*.java
jar cf overlay.jar -C overlay .
java -cp r8.jar com.android.tools.r8.D8 --min-api 26 --classpath before.jar --classpath classes --lib "$JAVA_HOME_21_X64" --output dex overlay.jar
java -Xmx6g -cp .:morphe.jar Join
java -cp .:apktool.jar Dump1814 result.dex rebuilt
python3 - <<'PY'
from pathlib import Path
base=Path('original')
new=Path('rebuilt')
a={i.relative_to(base) for i in base.rglob('*.smali')}
b={i.relative_to(new) for i in new.rglob('*.smali')}
assert not a-b
print('new',b-a)
assert all(str(p).startswith('hiro/swiftkey/Boost268') for p in b-a)
delta=[p for p in a if (base/p).read_bytes()!=(new/p).read_bytes()]
print('modified',len(delta),delta[:12])
assert delta==[Path('hiro/swiftkey/Panel263.smali')]
original=(base/delta[0]).read_text()
assert (new/delta[0]).read_text()==original.replace('Extend266;->alternative(', 'Boost268;->alternative(').replace('Recheck266;->choose(','Boost268;->choose(')
PY
javac --release 8 -encoding UTF-8 -cp overlay:classes:before.jar -d classes "$base"/Suite.java
java -Xverify:none -Xmx4g -cp classes:overlay:before.jar hiro.swiftkey.Suite control.tsv cases.tsv
