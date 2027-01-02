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
mkdir -p overlay dex
javac --release 8 -cp classes:before.jar -d classes "$base"/{Trial,Contracts,Bench}.java
javac --release 8 -cp classes:before.jar -d overlay "$base"/Boost270.java
jar cf overlay.jar -C overlay .
java -cp r8.jar com.android.tools.r8.D8 --min-api 26 --classpath before.jar --classpath classes --lib "$JAVA_HOME_21_X64" --output dex overlay.jar
java -Xmx6g -cp .:morphe.jar Join
"$JAVA_HOME_17_X64/bin/java" -cp .:apktool.jar Dump1814 result.dex rebuilt
java -Xmx6g -cp 'dex-tools-v2.4/lib/*' com.googlecode.dex2jar.tools.Dex2jarCmd -f -o after.jar result.dex > converted-after.log 2>&1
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
panel=Path("hiro/swiftkey/Panel263.smali")
old_call=b'invoke-static {v0, v13, v14, v8}, Lhiro/swiftkey/Boost270;->alternative(Lhiro/swiftkey/Flow263;Ljava/util/List;Ljava/lang/String;I)Ljava/lang/String;'
new_call=old_call.replace(b'v8}',b'v8, v10}').replace(b'String;I)',b'String;ILjava/lang/String;)')
assert norm(base/panel).count(old_call)==1
assert norm(base/panel).replace(old_call,new_call)==norm(new/panel)
assert panel in delta and all(p==panel or str(p).startswith(("hiro/swiftkey/Boost270$","hiro/swiftkey/Boost270.smali")) for p in delta)
print('UNCHANGED',len(a)-len(delta),'classes including model and personal store. Panel263 only supplies existing v10 to alternative.')
PY
sha256sum result.dex "$base"/Boost270.java
javac --release 8 -cp classes:after.jar -d classes "$base"/{Stress,ArtSmoke,RomanTest,Audit,Swap72,Probe72,Boundaries72}.java
java -Xverify:none -cp classes:after.jar hiro.swiftkey.Contracts
for f in hiro/swiftkey/Boost270.smali hiro/swiftkey/Panel263.smali;do test -s "rebuilt/$f";done
java -Xverify:none -cp classes:after.jar hiro.swiftkey.Audit require
java -Xverify:none -cp classes:after.jar hiro.swiftkey.ArtSmoke
java -Xverify:none -cp classes:after.jar hiro.swiftkey.RomanTest
java -Xverify:none -cp classes:after.jar hiro.swiftkey.Probe72 require
java -Xverify:none -cp classes:after.jar hiro.swiftkey.Swap72 require
java -Xverify:none -cp classes:after.jar hiro.swiftkey.Boundaries72
for seed in 217201 217202 217203 217204;do java -Xverify:none -cp classes:after.jar hiro.swiftkey.Stress "$seed";done
# Binary interface of the target build. Invoke both handle() and confirmLatin().
mkdir -p ui
python3 - <<'PY'
from pathlib import Path
for name,definition in {
'yb0.c0':'interface c0 { String c();boolean k();boolean i(); }',
'ec0.n':'interface n {}',
'ec0.x':'class x { public ec0.f a;public wb0.z0 e=new wb0.z0();public boolean C(){return true;} }',
'ec0.f':'class f implements n {public int b,c,d,e; public boolean m; public String a,token;public r40.d j=new r40.d();public de0.g i=new de0.g();public String s(){return token;} }',
'ec0.y':'class y implements r40.b {public int k;}',
'r40.b':'interface b {}',
'r40.c':'class c {public int e;public r40.b b=new ec0.y();public int c(){return e;}}',
'r40.d':'class d {public c entry=new c(); public c k(){return entry;} }',
'de0.g':'class g {public Object d;}',
'wb0.n0':'class n0 { public boolean f=true;public int g;public ec0.x b=new ec0.x(); public String sent;public boolean q(String s,boolean k,boolean a,boolean i){sent=s;return true;} }',
'wb0.z0':'class z0 {public boolean Y;}',
'wb0.j':'class j {public static final j c=new j();}',
'm40.z':'class z {public static final l40.c b=new l40.c();}',
'm40.h0':'class h0 implements m40.b {String w,t;public h0(String a,String b,l40.c ignored){w=a;}public String getUserFacingText(){return w;}public String getTrailingSeparator(){return t;}public void setTrailingSeparator(String s){t=s;}public l40.c subrequest(){return z.b;}}',
'ac0.b':'class b {public static int n;public static String value; public static void b(wb0.n0 x,m40.b c,ec0.n f,wb0.j j){n++;value=c.getUserFacingText()+c.getTrailingSeparator();}}',
}.items():
    p=Path('ui',name.replace('.','/')+'.java')
    p.parent.mkdir(exist_ok=True,parents=True)
    p.write_text("package "+name.split('.')[0]+"; public "+definition)
PY
javac --release 8 -cp classes:after.jar -d ui $(find ui -name '*.java') "$base"/SpaceCases.java
java -Xverify:none -cp ui:classes:after.jar hiro.swiftkey.SpaceCases
jar cf fixture.jar -C classes .
zip -dq fixture.jar 'android/*' 'hiro/swiftkey/Bench*' 'hiro/swiftkey/Misc*'
mkdir fixture
java -cp r8.jar com.android.tools.r8.D8 --min-api 26 --lib "$ANDROID_HOME/platforms/android-35/android.jar" --classpath after.jar --output fixture fixture.jar
# Android 35, fresh AVD, no accounts, no input data beyond synthetic cases.
set -euo pipefail
ANDROID_HOME=${ANDROID_HOME:?}
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
if ! test -e /dev/kvm;then echo 'No KVM access';exit 2;fi
sudo setfacl -m "u:$(whoami):rw" /dev/kvm || sudo chown "$(whoami)" /dev/kvm
export ANDROID_USER_HOME="$HOME/.android"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
unset ANDROID_SDK_HOME
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
img='system-images;android-35;default;x86_64'
set +o pipefail
yes | timeout 230 sdkmanager "$img" 'emulator' >img.log 2>&1 || { tail -c 650 img.log;exit 1; }
set -o pipefail
echo no | avdmanager create avd --force -n QA35 -k "$img" -p "$ANDROID_AVD_HOME/QA35.avd"
test -s "$ANDROID_AVD_HOME/QA35.avd/config.ini"
printf 'avd.ini.encoding=UTF-8\npath=%s\ntarget=android-35\n' "$ANDROID_AVD_HOME/QA35.avd" > "$ANDROID_AVD_HOME/QA35.ini"
emulator -list-avds
emulator -avd QA35 -no-window -no-audio -gpu swiftshader_indirect -no-snapshot -no-boot-anim -memory 2048 >emu.log 2>&1 &
trap 'adb emu kill || true' EXIT
pid=$!
for i in $(seq 1 45);do
  if ! kill -0 "$pid";then tail -c 1800 emu.log;exit 1;fi
  if adb devices | grep -q 'emulator-';then break;fi
  sleep 2
done
timeout 60 adb wait-for-device || { tail -c 1850 emu.log;exit 1; }
for i in $(seq 1 60);do if test "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1";then break;fi;sleep 2;done
adb shell getprop ro.build.fingerprint
adb shell getprop sys.boot_completed
adb push result.dex fixture/classes.dex /data/local/tmp/
adb shell chmod 444 /data/local/tmp/result.dex /data/local/tmp/classes.dex
adb shell "CLASSPATH=/data/local/tmp/result.dex:/data/local/tmp/classes.dex app_process / hiro.swiftkey.ArtSmoke" | tee smoke.txt
grep -q '^ART PASS' smoke.txt
