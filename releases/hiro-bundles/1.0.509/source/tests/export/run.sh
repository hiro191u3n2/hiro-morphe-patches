#!/usr/bin/env bash
# As in tests/robo. Android dialogs, guards and planning only. No hardware codecs.
set -euo pipefail
tools=$(cd "$1" && pwd)
here=$(cd "$(dirname "$0")" && pwd)
src=$(cd "$here/../.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cp="$tools/libs/*:$tools/compile/android-all.jar"
javac -J-Xmx240m -encoding UTF-8 -proc:none -cp "$cp" -d "$work" \
    "$src"/quality/stubs/*.java "$src"/stubs/com/mxtech/media/{a,b}.java \
    "$src"/quality/*.java "$here"/ExportTest.java
java -XX:ActiveProcessorCount=2 -Xmx440m -Djava.awt.headless=true -Drobolectric.offline=true \
    -Drobolectric.dependency.dir="$tools/sdk" -cp "$work:$cp" org.junit.runner.JUnitCore app.hiro.mxplay.ExportTest
