set -eu
cd "$1"
for i in Keys259 Shared263 JapaneseAssist FrequencyLearning TapKana Paths261 Assist262 UsageBridge 'JapaneseAssist$Frame' PredictionPins; do
  echo "### $i"
  grep -E '^\.(method|field) ' "original/hiro/swiftkey/$i.smali" | cut -c1-230
done
cd original/hiro/swiftkey
sed -n '/^.method static read(/,/^.end method/p' Keys259.smali | grep -v '^$'| head -120
sed -n '/^.method .* learn(/,/^.end method/p' PersonalChoices.smali | grep -v '^$'| head -100
sed -n '/^.method .* finish(/,/^.end method/p' Panel263.smali | grep -v '^$'| tail -99
cd "$1"
curl -fLsS --retry 2 -o tools.zip https://github.com/pxb1988/dex2jar/releases/download/v2.4/dex-tools-v2.4.zip
sha256sum tools.zip
unzip -qo tools.zip
java -Xmx6g -cp 'dex-tools-v2.4/lib/*' com.googlecode.dex2jar.tools.Dex2jarCmd -f -o before.jar baseline.dex 2>&1 | tail -c 1300
ls -l *.jar
javap -p -classpath before.jar hiro.swiftkey.Shared263 | head -50
