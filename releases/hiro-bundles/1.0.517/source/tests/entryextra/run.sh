#!/usr/bin/env bash
# JDK 21, Robolectric/JUnit and API 36/37 tools as for tests/robo.
set -euo pipefail
tools=$(cd "$1" && pwd)
here=$(cd "$(dirname "$0")" && pwd)
src=$(cd "${2:-$here/../..}" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
if [[ -n ${JAVA_HOME:-} ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
cp="$tools/libs/*:$tools/compile/android-all.jar"
javac -encoding UTF-8 -proc:none -cp "$cp" -d "$work" \
    "$src"/quality/stubs/*.java "$src"/stubs/com/mxtech/media/{a,b}.java \
    "$src"/quality/*.java "$src"/tests/metaextra/QualityMetaTest.java "$here"/QualityDialogTest.java
# Isolate API levels so both Android runtimes need not be resident at once.
for api in 36 37; do
  echo "Dialog tests, API $api"
  java -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -Xmx376m -Djava.awt.headless=true -Drobolectric.enabledSdks="$api" -Drobolectric.offline=true \
    -Drobolectric.dependency.dir="$tools/sdk" -cp "$work:$cp" org.junit.runner.JUnitCore app.hiro.mxplay.QualityDialogTest
done
