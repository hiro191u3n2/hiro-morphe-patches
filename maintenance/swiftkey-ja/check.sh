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

for i in 'TapRank$Plan' 'TapRank$Source' 'TapRank$Supplement' TapRank SenseRank MozcPool CorrectionKanji KeySwap UsageBridge; do 
 echo "###$i"
 grep -E '^\.method (public |static |constructor )|^\.field ' "original/hiro/swiftkey/$i.smali" | cut -c1-155 | head -100 || :
done
sed -n '/^.method .* finish(/,/^.end method/p' original/hiro/swiftkey/UsageBridge.smali | grep 'invoke-' | cut -c1-180
sed -n '/^.method .* refine(/,/^.end method/p' original/hiro/swiftkey/UsageBridge.smali | grep -B18 'TapRank;->plan'
sed -n '/^.method .* allowed(/,/^.end method/p' original/hiro/swiftkey/Assist262.smali | grep -v '^$'
cat > Probe.java <<'JAVA'
package hiro.swiftkey;
public class Probe {
 public static void main(String[] args){
 for(String a:args)System.out.println(a+"="+Shared263.read(a)+" / "+TapKana.hepburn(Shared263.read(a)));
 System.out.println("raw="+TapKana.read("denshaganakanakako"));
 Flow263 f=new Flow263(); f.begin("denshaganakanakako",new int[8192]);
 f.add("電車がなかなか子",1); f.add("電車がなかなか来ない",2);
 f.build();
 System.out.println("built "+f.n+" "+f.raw);
 }
}
JAVA
javac --release 8 -cp before.jar:classes -d classes Probe.java
java -Xverify:none -cp classes:before.jar hiro.swiftkey.Probe 今日は遅れる 帰ってきた 乾杯 入力 ご飯 映画を観た たべて 仕事
