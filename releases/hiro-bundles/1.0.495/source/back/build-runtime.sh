#!/usr/bin/env bash
# Rebuild the dedicated extension from the versioned OneBack sources in this repo.
# Usage: build-runtime.sh <releases/tiktok4743backfix/src/oneback> <tools> <extensions>
set -euo pipefail
base=$(realpath "$1")
tools=$(realpath "$2")
mkdir -p "$3"
out=$(realpath "$3")
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cd "$tmp"
mkdir -p runtime stubs tests compiled classic host dex
cp "$base/runtime/"*.java runtime/
cp -R "$base/test-stubs4743/." stubs/
cp "$base/test-runtime/Back4743NativeBackTest.java" tests/
# 48.1.3's TabAbilityAssem.I51 reports the direct child of page_feed.
# sT1 would return the inner For You/Following tab instead.
sed -i -E 's/\btB0\b/M60/g;s/\btv2\b/I51/g;s/\bjI0\b/ka0/g;s/\bw33\b/vb3/g;s/\bs33\b/rb3/g;s/\bi33\b/hb3/g;s/\bj33\b/ib3/g;s/\bLJLI\b/LJLJI/g;s/\bIr1\b/ol2/g;s/47\.4\.3/48.1.3/g;s/4743/4813/g;s@LX/1AA5@LX/04N1@g' runtime/TikTok*.java runtime/OneBackExit.java tests/Back4743NativeBackTest.java $(find stubs/com/bytedance stubs/com/ss -name '*.java' | sort)
mv tests/Back4743NativeBackTest.java tests/Back4813NativeBackTest.java
javac -proc:none -source 8 -target 8 -Xlint:-options -encoding UTF-8 -cp "$tools/android.jar" -d compiled runtime/*.java
# Keep the legacy fixture dependencies on the classpath. Override only the
# classes that describe the new app's navigation API for this test suite.
javac -proc:none -source 8 -target 8 -Xlint:-options -encoding UTF-8 -cp "compiled:$tools/android.jar" -d classic \
    $(find "$base/test-stubs" -name '*.java' | sort) \
    $(find "$base/test-runtime" -name '*.java' ! -name 'Back47*' | sort)
javac -proc:none -source 8 -target 8 -Xlint:-options -encoding UTF-8 -cp "classic:compiled:$tools/android.jar" -d host $(find stubs -name '*.java' | sort) tests/*.java
java -ea -Xmx110m -cp "host:classic:compiled:$tools/android.jar" app.hiro.oneback.runtime.Back4813NativeBackTest
java -Xmx220m -cp "$tools/r8.jar" com.android.tools.r8.D8 --min-api 23 --lib "$JAVA_HOME" --lib "$tools/android.jar" --output dex compiled/app/hiro/oneback/runtime/*.class
cp dex/classes.dex "$out/oneback_tiktok4813.mpe"
