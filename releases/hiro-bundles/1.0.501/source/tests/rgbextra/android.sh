#!/bin/bash
set -euo pipefail
tools=$(realpath "${1:?Robolectric directory with libs, compile and sdk}")
runtime=$(realpath "${2:?path to QualityRgb.java}")
here=$(dirname "$0")
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cp="$tools/libs/*:$tools/compile/android-all.jar"
javac -encoding UTF-8 -proc:none -cp "$cp" -d "$tmp" "$runtime" "$here/RgbAndroidTest.java"
java -XX:ActiveProcessorCount=2 -Xmx900m -Djava.awt.headless=true -Drobolectric.offline=true -Drobolectric.dependency.dir="$tools/sdk" -cp "$tmp:$cp" org.junit.runner.JUnitCore app.hiro.mxplay.RgbAndroidTest
