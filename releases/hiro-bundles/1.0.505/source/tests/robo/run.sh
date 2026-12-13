#!/usr/bin/env bash
# JDK 21, Robolectric 4.18.1 and JUnit 4.13.2 with dependencies in libs/,
# android-all.jar in compile/, instrumented API 36 & 37 jars in sdk/.
set -euo pipefail
tools=$(cd "${1:?provide the directory containing compile, sdk, and libs}" && pwd)
cd "$(dirname "$0")/../.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
if [[ -n ${JAVA_HOME:-} ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
cp="$tools/libs/*:$tools/compile/android-all.jar"
javac -encoding UTF-8 -proc:none -cp "$cp" -d "$work" \
    stubs/com/mxtech/{media,videoplayer}/*.java runtime/{DisplayRate,Seek,OpenVideo}.java \
    tests/robo/PlaybackAndroidTest.java
java -Djava.awt.headless=true -Drobolectric.offline=true -Drobolectric.dependency.dir="$tools/sdk" \
    -cp "$work:$cp" org.junit.runner.JUnitCore app.hiro.mxplay.PlaybackAndroidTest
