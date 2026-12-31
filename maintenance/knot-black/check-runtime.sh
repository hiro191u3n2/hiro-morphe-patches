#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
p=qa/black
mkdir -p "$p"
python3 verify/stubs.py
unzip -p Hiro_Morphe_Patches_v"$(cat version)".mpp extensions/knot_pure_black.mpe > "$p/runtime.dex"
cmp "$p/runtime.dex" runtimeDex/classes.dex
java -cp "d2j/*" com.googlecode.dex2jar.tools.Dex2jarCmd -f -o "$p/runtime.jar" "$p/runtime.dex"
javac -encoding UTF-8 -g -proc:none -cp apiClasses:"$p/runtime.jar" -d "$p/classes" $(find "$p/stubs" -name '*.java') verify/Probe.java
java -cp "$p/classes:apiClasses:$p/runtime.jar:bin:d2j/*" Frames "$p/runtime.jar" "$p/test.jar"
java -Xverify:all -cp "$p/classes:apiClasses:$p/test.jar" app.zipper.knot.Probe
