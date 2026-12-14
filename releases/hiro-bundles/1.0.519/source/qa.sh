#!/bin/bash
set -euo pipefail
R=${1:?Robolectric directory}
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
if [ -n "${2:-}" ];then export JAVA_HOME="$2"; export PATH="$2/bin:$PATH";fi
cp="$tmp:$R/compile/android-all.jar:$R/libs/*"
javac -encoding UTF-8 -proc:none -cp "$cp" -d "$tmp" src/*.java stubs/*.java qa/*Test.java
java -Xmx370m -XX:ActiveProcessorCount=3 -Drobolectric.offline=true -Drobolectric.dependency.dir="$R/sdk" -cp "$cp" org.junit.runner.JUnitCore $(for n in qa/*Test.java; do echo "app.zipper.knot.$(basename "$n" .java)"; done)
