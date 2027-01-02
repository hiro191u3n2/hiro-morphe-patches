set -eu
cd "$1/original/hiro/swiftkey"
for i in Order266 Recheck266 Trust266 Extend266 Morph266 Tok266 Decision265 PersonalChoices Emoji267; do
  echo "=== $i"
  grep '^.method ' "$i.smali" | head -60
done
grep -H -e 'Order266;->' -e 'Emoji267;->typing' -e 'Trust266;->' -e 'Recheck266;->' *.smali | head -80
sed -n '/^\.method .* rank(/,/^.end method/p' FrequencyLearning.smali | grep -E 'invoke-|return-object' | tail -80
head -180 Order266.smali
head -130 Extend266.smali
ls -l "$1"/baseline.dex
