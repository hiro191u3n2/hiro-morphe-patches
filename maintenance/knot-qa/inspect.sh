set -euo pipefail
curl -fsSL --retry 3 https://github.com/2b-zipper/Knot/releases/download/v3.4.0-beta1/Knot-v3.4.0-beta1.apk -o beta.apk
curl -fsSL --retry 3 https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-v1.0.595/Hiro_Morphe_Patches_v1.0.595.mpp -o prev.mpp
echo '79083471fd4263c5912cef8a16e1cbef425d73d651cece4438a87bcb98680bf0  beta.apk
c9ca7ef60929f010c4c4303309f14b9e8a269d64f0cafe3c228811fb3dff7f31  prev.mpp
e37c83f62ef6c68a224714d63fe4b436e659535fd5b5fecbe1ff9ab5b012eb8e  releases/hiro-bundles/1.0.595/source.zip'|sha256sum -c -
unzip -q releases/hiro-bundles/1.0.595/source.zip -d candidate
cd candidate
ls -1 tools
aapt=$(find "$ANDROID_HOME/build-tools" -name aapt2|sort -V|tail -1)
"$aapt" dump badging ../beta.apk|head -6 || :
grep -rnE 'MessageReadSheet|loadReaders|onHostResume|onHostDestroy|3\.3\.1|UnsendProtector' --include='*.java' . |cut -c1-230|head -130 || :
python3 - <<'PY'
import zipfile
z=zipfile.ZipFile('../prev.mpp')
for n in z.namelist():
 d=z.read(n)
 if ('knot' in n.lower() and n.endswith('.class') and '$' not in n) or any(v in d for v in (b'3.3.1',b'MessageReadSheet',b'loadReaders',b'onHostResume',b'onHostDestroy',b'UnsendProtector')):
  print(n, len(d),d.count(b'3.3.1'),d.count(b'30301'),*[str(v) for v in (b'MessageReadSheet',b'loadReaders',b'onHostResume',b'onHostDestroy',b'UnsendProtector') if v in d])
PY
curl -fsSL --retry 3 https://github.com/MorpheApp/morphe-desktop/releases/download/v2.8.0/morphe-desktop-2.8.0-all.jar -o morphe.jar
echo "75553a93e8fe8e12032a0e0ce1129191a8acd6e8198362e43dc2611214e5ead0  morphe.jar"|sha256sum -c -
java -jar morphe.jar patch --validate --unsigned --save-original=OFF -p ../prev.mpp -o probe.apk -r prev.json ../beta.apk >before.log 2>&1 || tail -50 before.log
head -c 1500 prev.json || :
unzip -qq ../prev.mpp -d unpacked
find unpacked -name '*.class'|grep -i 'knot' |xargs -r grep -al '3\.3\.1' |head -2|while read f;do javap -c -p "$f" |grep -C10 '3\.3\.1'|head -55 || :;done
