#!/usr/bin/env bash
# Supply the offline Robolectric tool directory used by the other Android tests.
set -euo pipefail
tools=$(cd "$1" && pwd)
here=$(cd "$(dirname "$0")" && pwd)
src=$(cd "$here/../.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
if [[ -n ${JAVA_HOME:-} ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
cp="$tools/libs/*:$tools/compile/android-all.jar"
javac -encoding UTF-8 -proc:none -cp "$cp" -d "$work" \
    "$src/quality/QualityHud.java" "$here/QualityHudTest.java"
java -XX:ActiveProcessorCount=2 -Xmx600m -Djava.awt.headless=true -Drobolectric.offline=true \
  -Drobolectric.dependency.dir="$tools/sdk" -cp "$work:$cp" org.junit.runner.JUnitCore app.hiro.mxplay.QualityHudTest
