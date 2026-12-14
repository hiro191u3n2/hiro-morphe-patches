#!/usr/bin/env bash
set -euo pipefail
tools=$(cd "${1:?provide Robolectric dependencies as for tests/robo}" && pwd)
cd "$(dirname "$0")/../.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
if [[ -n ${JAVA_HOME:-} ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
cp="$tools/libs/*:$tools/compile/android-all.jar"
# The default contract stub does not have Activity as its base, unlike the installed MX.
sed 's/public class ActivityScreen {/public class ActivityScreen extends android.app.Activity {/' \
    stubs/com/mxtech/videoplayer/ActivityScreen.java > "$work/ActivityScreen.java"
javac -encoding UTF-8 -proc:none -cp "$cp" -d "$work" \
    stubs/com/mxtech/media/*.java stubs/com/mxtech/videoplayer/l.java "$work/ActivityScreen.java" \
    runtime/PerfInfo.java tests/perfextra/PerfTest.java
java -Xmx700m -XX:ActiveProcessorCount=2 -Djava.awt.headless=true -Drobolectric.offline=true \
    -Drobolectric.dependency.dir="$tools/sdk" -cp "$work:$cp" org.junit.runner.JUnitCore app.hiro.mxplay.PerfTest
