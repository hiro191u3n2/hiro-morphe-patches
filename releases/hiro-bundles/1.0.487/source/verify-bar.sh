#!/usr/bin/env bash
# Arguments: APK under test, expected stableBar (true or false), output directory.
# Requires JDK 21, Python 3 with Enjarify, dexlib2 from Morphe, JUnit 4 and Robolectric.
set -euo pipefail
apk=$(realpath "$1")
stable=$2
out=$(realpath -m "$3")
: "${PROVIDER_JAR:?Set PROVIDER_JAR to the Morphe provider jar}"
: "${ROBO_CP:?Set ROBO_CP to the JUnit/Robolectric/Android compilation classpath}"
: "${ROBO_SDK:?Set ROBO_SDK to the offline Robolectric SDK jars directory}"
cd "$(dirname "$0")"
mkdir -p "$out"/{tests,tools,inputs}
python3 SelectBarDex.py "$apk" "$out/inputs"
javac -encoding UTF-8 -proc:none -cp "$PROVIDER_JAR" -d "$out/tools" SliceFull.java
java -cp "$out/tools:$PROVIDER_JAR" SliceFull "$out/slice.dex" "$out"/inputs/classes*.dex
python3 -m enjarify.main -f "$out/slice.dex" -o "$out/slice.jar"
javac -encoding UTF-8 -proc:none -d "$out/tests" -cp "$out/slice.jar:$ROBO_CP" BarPositionTest.java CombinedTest.java
java -Xmx750m -XX:ActiveProcessorCount=2 -DstableBar="$stable" -Drobolectric.offline=true -Drobolectric.dependency.dir="$ROBO_SDK" -cp "$out/slice.jar:$out/tests:$ROBO_CP" org.junit.runner.JUnitCore app.morphe.extension.tiktok.feed.BarPositionTest app.morphe.extension.tiktok.feed.CombinedTest
