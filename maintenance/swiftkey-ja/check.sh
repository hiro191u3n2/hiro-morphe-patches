set -eu
(
cd "$1/original/hiro/swiftkey"
for i in Panel263 Shared263 Recheck266; do
  echo "@@$i"
  sed -n '/^\.method static \(finish\|choose\|restore\|read\|paths\)(/,/^.end method/p' "$i.smali" | grep -v '^$' | cut -c1-210
done
for i in Shared263 Flow263 Reading209 RankLex Native245 Assist262 Profile263 Trust265; do
  grep -E '^\.(method|field) ' "$i.smali" | cut -c1-160 || :
done
sed -n '/^\.method .* alternative(/,/^.end method/p' Extend266.smali | grep -v '^$'
)
set -euo pipefail
base=$PWD
tmp="$1"
cd "$tmp"
curl -fLsS --retry 3 -o morphe.jar https://github.com/MorpheApp/morphe-desktop/releases/download/v1.17.0-dev.6/morphe-desktop-1.17.0-dev.6-all.jar
echo "b98ca01f1eaac8ea66a8c44a0555a08a9d200e8847dcc200723e5574b8d67c58  morphe.jar" | sha256sum -c -
curl -fLsS --retry 3 -o r8.jar https://storage.googleapis.com/r8-releases/raw/8.7.18/r8.jar
echo "badba8e0fd96dc9f41f53a0686f20fc08f1172a9816461fec13b6635b7c883fa  r8.jar" | sha256sum -c -
export PATH="$JAVA_HOME_21_X64/bin:$PATH"
javap -cp morphe.jar com.android.tools.smali.dexlib2.immutable.ImmutableMethod com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation com.android.tools.smali.dexlib2.immutable.ImmutableClassDef | grep 'public com.android'
javap -cp apktool.jar brut.androlib.smali.SmaliBuilder
