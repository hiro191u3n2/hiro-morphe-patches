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
echo CLASSES
ls original/hiro/swiftkey | grep -iE 'spac|bracket|emoji|gif|commit|delete|priva|protect|personal|pin|hold|popup|recent|memory|usage|shortcut|policy|focus|session|security|cache|dot|caret|gesture|english|tap|enter|attach|mark|touch|cut|theme|label|layer|span' | grep -v '\$' | cut -d. -f1 | paste -sd' '
echo STUBS
ls "$root"/tests
ls /dev/kvm || true
adb devices || true
unzip -l base.mpp | grep -E 'mpe|MANIFEST'
for f in Boost268 Assist262; do sed -n '/^\.method static \(fits\|make\)(/,/^\.end method/p' original/hiro/swiftkey/$f.smali | grep -vE '^\s*(\.line|\.local|\.end local|\.restart|$)' ; done
javac --release 8 -cp classes:before.jar -d classes "$base"/{Trial,Audit,Bench}.java
head -32 "$base"/control.tsv > bench.tsv
python3 "$base"/cases269.py bench.tsv bench.keys bench.gold
java -Xverify:none -Xmx3g -cp classes:before.jar hiro.swiftkey.Bench before
java -Xverify:none -Xmx3g -cp classes:before.jar hiro.swiftkey.Audit
python3 "$base"/score269.py bench.gold before.0
