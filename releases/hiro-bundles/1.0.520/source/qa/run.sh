#!/bin/bash
set -euo pipefail
R=${1:?Robolectric directory}
src=${2:-../src/CommentGap.java}
tmp=$(mktemp -d "$PWD"/robo.XXXXXX)
trap 'rm -rf "$tmp"' EXIT
cp="$tmp:$R/compile/android-all.jar:$R/libs/*"
javac -encoding UTF-8 -proc:none -cp "$cp" -d "$tmp" "$src" CommentGapTest.java
java -Xmx320m -Djava.io.tmpdir="$tmp" -XX:ActiveProcessorCount=2 -Drobolectric.offline=true -Drobolectric.dependency.dir="$R/sdk" -cp "$cp" org.junit.runner.JUnitCore app.hiro.tiktokcomments4813.runtime.CommentGapTest
