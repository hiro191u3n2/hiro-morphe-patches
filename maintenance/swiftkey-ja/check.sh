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
set +e
set -uo pipefail
r="$base/../../releases/swiftkey1823-306/src/tests"
mkdir -p extra
cp base.mpp bundle.jar
javac -proc:none -cp bundle.jar:morphe.jar -d extra "$base"/PrivacyGuardTest.java && java -cp extra:bundle.jar:morphe.jar PrivacyGuardTest fixtures
unzip -Z1 base.mpp | grep -Ei 'queue|telemetry|privacy|manifest' | head -30
for spec in 'emoji_footer_host_stubs host/EmojiFooterHostTest.java hiro.swiftkey.EmojiFooterHostTest' 'japanese_start_stubs japanese_start_host JapaneseStartHostTest' 'emoji_slide_host_stubs emoji_slide_host hiro.swiftkey.EmojiSlideHostTest'; do
 read -r stub test cls <<<"$spec"; echo "SUITE $cls"
 mkdir -p "$stub"
 javac --release 8 -cp before.jar:classes -d "$stub" $(find "$r/$stub" "$r/$test" -name '*.java') 2>&1 | head -15 && java -Xverify:none -cp "$stub:before.jar:classes" "$cls" 2>&1 | head -c 750
done
echo SPACE
echo 'package com.microsoft.fluency; public final class Japanese { public static String romajiToHiragana(String s){return "kyou".equalsIgnoreCase(s)?"きょう":s;} }' > Japanese.java
javac --release 8 -cp classes:before.jar -d extra Japanese.java "$root"/tests/{SpaceConversionTest,StateCacheRegression,ContextSelectionRegression}.java 2>&1 | head -20 && for cls in SpaceConversionTest ContextSelectionRegression; do java -Xverify:none -cp extra:classes:before.jar hiro.swiftkey.$cls 2>&1 | head -c 550; done
for cls in Spacing257 Emoji267 EmojiCandidates BracketPairs PersonalChoices SpaceDot RecentGif LineEnter TouchCalibration TapKana; do echo "PROBE $cls"; grep -E '^\.method' original/hiro/swiftkey/$cls.smali | grep -v 'private' | cut -c1-125 | head -30; done
echo 'ANDROID'
ls "$ANDROID_HOME"/{platforms,platform-tools,system-images} || true
"$ANDROID_HOME"/platform-tools/adb devices || true
true
