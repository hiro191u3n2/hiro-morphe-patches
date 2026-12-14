#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
javac -proc:none --release 8 -Xlint:-options -encoding UTF-8 -d "$tmp" "$here"/../../quality/QualityClock.java "$here"/ClockTest.java
java -cp "$tmp" app.hiro.mxplay.ClockTest
javap -p -c -classpath "$tmp" app.hiro.mxplay.QualityClock > "$tmp"/code
sed -n '/^  int configure(/,/^  java.lang.String stats(/p' "$tmp"/code > "$tmp"/hot
grep -q 'int plan(' "$tmp"/hot
if grep -Eq ':[[:space:]]+(anewarray|newarray|new|monitorenter)([[:space:]]|$)' "$tmp"/hot; then
    echo 'Unexpected allocation or monitor in per-frame code' >&2
    exit 1
fi
echo 'PASS no allocation or monitor bytecode in planning or metering'
