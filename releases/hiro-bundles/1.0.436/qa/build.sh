set -euo pipefail
: "${TOOLS:?tools directory}" "${BASE_MPP:?base bundle}" "${VERSION:?release version}"
if [[ ! -d src/resources/res/drawable-nodpi ]]; then python qa/make_resources.py; fi
mkdir -p build/{provider,runtime,pdex,rdex}
for part in provider runtime; do
 if [[ "$part" == provider ]]; then cp="$TOOLS/morphe.jar"; dex=pdex; min=26; else cp="$TOOLS/android.jar"; dex=rdex; min=19; fi
 java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8 -cp "$cp" -d build/"$part" src/"$part"/*.java
 java -m jdk.jartool/sun.tools.jar.Main cf build/"$part".jar -C build/"$part" .
 java -Xmx700m -cp "$TOOLS/r8-8.7.18.jar" com.android.tools.r8.D8 --min-api "$min" --lib "$TOOLS/java-base.jar" --lib "$TOOLS/android.jar" --output build/"$dex" build/"$part".jar
done
unzip -p "$BASE_MPP" classes.dex > build/base.dex
java -cp "$TOOLS/morphe.jar" qa/Merge.java build/base.dex build/pdex/classes.dex build/merged.dex
python qa/package.py
