set -eu
cp Join.java "$1"
cd "$1/original/hiro/swiftkey"
sed -E '/^$|^ *\.|^ *#|^ *:array/d' Panel263.smali | cut -c1-180 | head -450
for i in Panel263 Flow263 PersonalChoices\$Profile Lexical266 PredictionPins TapRank ReadingPool; do
 echo "$i"; grep -E '^\.(method|field) ' "$i.smali" | cut -c1-210 | head -100
done
grep -H 'Panel263;->' *.smali | grep -v '^Panel263.smali' | head -30 || :
sed -n '/^\.method static suffix(/,/^.end method/p' Extend266.smali | grep -v '^$' | head -155
unzip -lv "$1"/base.mpp | grep 'swiftkey_japanese.mpe'
cd "$1"
javac -cp apktool.jar Join.java
