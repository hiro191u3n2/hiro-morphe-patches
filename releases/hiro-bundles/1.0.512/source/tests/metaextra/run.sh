#!/usr/bin/env bash
# Robolectric API 36 and 37, JDK 21; same dependencies as playback tests.
set -euo pipefail
tools=$(cd "$1" && pwd)
cd "$(dirname "$0")/../.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
if [[ -n ${JAVA_HOME:-} ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
cp="$tools/libs/*:$tools/compile/android-all.jar"
javac -encoding UTF-8 -proc:none -cp "$cp" -d "$work" quality/QualityMeta.java tests/metaextra/QualityMetaTest.java
java -Xmx650m -XX:ActiveProcessorCount=2 -Djava.awt.headless=true -Drobolectric.offline=true \
    -Drobolectric.dependency.dir="$tools/sdk" -cp "$work:$cp" org.junit.runner.JUnitCore app.hiro.mxplay.QualityMetaTest
