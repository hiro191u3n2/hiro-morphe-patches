set -euo pipefail
curl -fsSL --retry 3 https://github.com/2b-zipper/Knot/releases/download/v3.4.0-beta1/Knot-v3.4.0-beta1.apk -o beta.apk
curl -fsSL --retry 3 https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-v1.0.595/Hiro_Morphe_Patches_v1.0.595.mpp -o prev.mpp
echo '79083471fd4263c5912cef8a16e1cbef425d73d651cece4438a87bcb98680bf0  beta.apk
c9ca7ef60929f010c4c4303309f14b9e8a269d64f0cafe3c228811fb3dff7f31  prev.mpp
e37c83f62ef6c68a224714d63fe4b436e659535fd5b5fecbe1ff9ab5b012eb8e  releases/hiro-bundles/1.0.595/source.zip'|sha256sum -c -
unzip -q releases/hiro-bundles/1.0.595/source.zip -d candidate
cd candidate

cp ../prev.mpp old.mpp
cp ../beta.apk original.apk
mkdir -p host/compat
cp ../maintenance/knot-qa/{Knot340.java,Adapt.java} host/compat/
curl -fsSL --retry 3 https://github.com/MorpheApp/morphe-desktop/releases/download/v2.8.0/morphe-desktop-2.8.0-all.jar -o morphe.jar
echo "75553a93e8fe8e12032a0e0ce1129191a8acd6e8198362e43dc2611214e5ead0  morphe.jar"|sha256sum -c -
bash ../maintenance/knot-qa/adapt.sh
for name in ReadTimePatch RecallInjection BadgeSupport;do
 javap -c -p raw/app/hiro/knot/patches/$name.class |grep -E 'String |3\.3\.1' |grep -E 'MessageRead|show\(|Unsend|Reader|Read|Version|[0-9]\.[0-9]\.|unsend'|head -50 || :
done
python3 - <<'PY'
import zipfile,pathlib
with zipfile.ZipFile('old.mpp') as z, zipfile.ZipFile('preview.mpp','w') as o:
 for n in z.namelist():
  f=pathlib.Path('migrated',n)
  o.writestr(n,f.read_bytes() if f.is_file() else z.read(n))
 o.write('migrated/app/hiro/knot/patches/Knot340.class','app/hiro/knot/patches/Knot340.class')
PY
javac -proc:none -cp morphe.jar -d bin tools/*.java
java -Xverify:all -cp bin:morphe.jar BundleCatalog preview.mpp > inventory.tsv
grep zipper inventory.tsv
timeout 24s java -jar morphe.jar patch --validate --unsigned --save-original=OFF -p preview.mpp -r attempt.json -o result.apk original.apk >try.log 2>&1 || tail -95 try.log
cat attempt.json || :

ls -l
javac -proc:none -cp morphe.jar -d bin tools/*.java
ln -s "$(find "$ANDROID_HOME/platforms" -name android.jar|sort -V|tail -1)" android.jar
if [ -f result.apk ];then
 java -cp bin:morphe.jar:android.jar LinkTest original.apk original.apk > old.links
 java -cp bin:morphe.jar:android.jar LinkTest original.apk result.apk > new.links
 diff -u old.links new.links || :
fi
bt=$(find "$ANDROID_HOME/build-tools" -name d8|sort -V|tail -1)
"$bt" --min-api 26 --release --lib android.jar --classpath morphe.jar --classpath raw --output classes340 $(find migrated -name '*.class' |sort)
java -cp bin:morphe.jar Merge raw/classes.dex classes340/classes.dex android340.dex
