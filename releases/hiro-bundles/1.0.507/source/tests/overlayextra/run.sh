#!/usr/bin/env bash
# Supply JUnit/Robolectric jars, android-all.jar and instrumented Android 36/37 SDKs as in tests/robo.
set -euo pipefail
tools=$(cd "$1" && pwd)
cd "$(dirname "$0")/../.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
if [[ -n ${JAVA_HOME:-} ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
cp="$tools/libs/*:$tools/compile/android-all.jar"
javac -encoding UTF-8 -proc:none -cp "$cp" -d "$work" \
  stubs/com/mxtech/{media,videoplayer}/*.java runtime/Overlay.java tests/overlayextra/OverlayTest.java
java -Djava.awt.headless=true -Drobolectric.offline=true -Drobolectric.dependency.dir="$tools/sdk" \
  -cp "$work:$cp" org.junit.runner.JUnitCore app.hiro.mxplay.OverlayTest
