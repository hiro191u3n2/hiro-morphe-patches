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
javac --release 8 -cp classes:before.jar -d classes "$base"/{Trial,Audit}.java
mkdir overlay
javac --release 8 -cp classes:before.jar -d overlay "$base"/Boost270.java
java -Xverify:none -cp overlay:classes:before.jar hiro.swiftkey.Audit
( set +e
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
javac --release 8 -cp classes:before.jar -d ui $(find ui -name '*.java') "$base"/SpaceCases.java
java -Xverify:none -cp ui:classes:before.jar hiro.swiftkey.SpaceCases

cp base.mpp bundle.jar
mkdir extra
javac -proc:none -cp bundle.jar:morphe.jar -d extra "$base"/{PrivacyGuardTest,ManifestTest}.java
java -cp extra:bundle.jar:morphe.jar PrivacyGuardTest fixtures
cat > Isolate.java <<'EOF'
import jdk.internal.org.objectweb.asm.*;
import java.nio.file.*;
public final class Isolate {
  public static void main(String[] a)throws Exception{
    Path p=Paths.get(a[0]);
    ClassReader r=new ClassReader(Files.readAllBytes(p));
    ClassWriter w=new ClassWriter(0);
    r.accept(new ClassVisitor(Opcodes.ASM8,w){
        public MethodVisitor visitMethod(int acc,String name,String desc,String sig,String[] ex){
           if(name.equals("<clinit>"))return null;
           return super.visitMethod(acc,name,desc,sig,ex);
        }
    },0);
    Files.write(p,w.toByteArray());
  }
}
EOF
# Keep apply() intact in a test-only JVM copy. Android Manager uses its own
# FormFactor enum unavailable in this older desktop runtime.
name=app/hiro/swiftkeyqueue/patches/LockFreeQueuePatch.class
unzip -o bundle.jar "$name" -d extra
java --add-exports java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED Isolate.java "extra/$name"
java -cp extra:bundle.jar:morphe.jar app.hiro.swiftkeyqueue.patches.ManifestTest
r="$base/../../releases/swiftkey1823-306/src/tests"
mkdir jp
javac --release 8 -cp before.jar:classes -d jp $(find "$r/japanese_start_stubs" "$r/japanese_start_host" -name '*.java')
java -Xverify:none -cp jp:before.jar:classes JapaneseStartHostTest
javac --release 8 -cp classes:before.jar -d classes "$base"/RomanTest.java
java -Xverify:none -cp overlay:classes:before.jar hiro.swiftkey.RomanTest
grep -nE 'Boost270|Boost268;->valid|Flow263;->raw|->length' original/hiro/swiftkey/Panel263.smali | tail -28
true

)
cat "$base"/{control,holdout,unseen}.tsv > dev.tsv
awk 'NF{print}' "$base"/{sealed270,replicate270}.tsv > previous.tsv
for phase in previous; do
  file="$base/$phase.tsv"
  if test -e "$phase.tsv";then file="$phase.tsv";fi
  python3 "$base"/cases269.py "$file" "$phase.keys" "$phase.gold"
  java -Xverify:none -Xmx3g -cp classes:before.jar hiro.swiftkey.Trial "$phase.keys" "$phase.old"
  java -Xverify:none -Xmx3g -cp overlay:classes:before.jar hiro.swiftkey.Trial "$phase.keys" "$phase.new"
  python3 "$base"/score269.py "$phase.gold" "$phase.old" "$phase.new"
done
python3 - <<'PY'
from pathlib import Path
def rows(s):return Path('previous.'+s).read_text().splitlines()
for l,a,b in zip(rows('gold'),rows('old'),rows('new')):
    y=l.split('\t')[3]
    if a!=b and any((y in a.split('\t')[1:k])!=(y in b.split('\t')[1:k]) for k in (2,4,999)):
        print('DELTA',l,a[:115],b[:115])
PY
