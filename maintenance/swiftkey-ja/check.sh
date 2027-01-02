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
javac --release 8 -cp classes:before.jar -d classes "$base"/{Trial,Audit,Bench}.java
head -32 "$base"/control.tsv > bench.tsv
python3 "$base"/cases269.py bench.tsv bench.keys bench.gold
java -Xverify:none -Xmx3g -cp classes:before.jar hiro.swiftkey.Bench before
java -Xverify:none -Xmx3g -cp classes:before.jar hiro.swiftkey.Audit
mkdir -p overlay
javac --release 8 -cp classes:before.jar -d overlay "$base"/Boost270.java
java -Xverify:none -Xmx3g -cp overlay:classes:before.jar hiro.swiftkey.Bench after
java -Xverify:none -Xmx3g -cp overlay:classes:before.jar hiro.swiftkey.Audit require
python3 "$base"/score269.py bench.gold before.0 after.0
cp base.mpp bundle.jar
mkdir extra
javac -proc:none -cp bundle.jar:morphe.jar -d extra "$base"/PrivacyGuardTest.java 
java -cp extra:bundle.jar:morphe.jar PrivacyGuardTest fixtures
javap -cp bundle.jar -p app.hiro.swiftkeyqueue.patches.LockFreeQueuePatch
cd original/hiro/swiftkey
for cls in SpaceConversion Emoji267 Spacing257 EmojiFooter EmojiPanelUi LineEnterGesture JapaneseStart FlickSymbols TapMemory;do echo "ABI $cls";grep '^\.method' $cls.smali|cut -c1-120|head -20 || true; done
for f in 'Spacing257 join' 'Emoji267 read' 'Emoji267 entry'; do set -- $f; sed -n "/^\.method static $2(/,/^\.end method/p" "$1.smali" | grep -vE '^\s*(\.line|\.local|\.end local|\.restart|$)'|head -70 || true;done