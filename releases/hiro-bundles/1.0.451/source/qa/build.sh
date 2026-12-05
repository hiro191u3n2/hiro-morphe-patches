set -euo pipefail
: "${TOOLS:?tools directory}" "${BASE_MPP:?base bundle}" "${VERSION:?release version}"
python qa/make_resources.py
rm -rf build/{provider,runtime,pdex,rdex}
mkdir -p build/{provider,runtime,pdex,rdex}
mkdir -p build/host-api
java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -d build/host-api qa/host-api/it/braincrash/volumeace/LockServicePro.java
java -m jdk.jartool/sun.tools.jar.Main cf build/host-api.jar -C build/host-api .
for part in provider runtime; do
 if [[ "$part" == provider ]]; then cp="$TOOLS/morphe.jar"; dex=pdex; min=26; else cp="$TOOLS/android.jar:build/host-api.jar"; dex=rdex; min=19; fi
 java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8 -cp "$cp" -d build/"$part" src/"$part"/*.java
 java -m jdk.jartool/sun.tools.jar.Main cf build/"$part".jar -C build/"$part" .
 java -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -Xmx300m -cp "$TOOLS/r8-8.7.18.jar" com.android.tools.r8.D8 --min-api "$min" --classpath build/host-api.jar --lib "$TOOLS/java-base.jar" --lib "$TOOLS/android.jar" --output build/"$dex" build/"$part".jar
done
unzip -p "$BASE_MPP" classes.dex > build/base.dex
java -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -Xmx220m -cp "$TOOLS/morphe.jar" qa/Merge.java build/base.dex build/pdex/classes.dex build/merged.dex
python qa/package.py
