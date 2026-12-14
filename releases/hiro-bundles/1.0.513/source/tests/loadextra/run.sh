#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
javac -proc:none --release 8 -Xlint:-options -encoding UTF-8 -d "$tmp" "$here"/../../quality/QualityLoad.java "$here"/LoadTest.java
java -cp "$tmp" app.hiro.mxplay.LoadTest
javap -p -c -classpath "$tmp" app.hiro.mxplay.QualityLoad > "$tmp"/code
# Allocation is confined to session construction and UI formatting.
sed -n '/^  void cadence(/,/^  java.lang.String stats(/p' "$tmp"/code > "$tmp"/hot
grep -q 'boolean record(' "$tmp"/hot
if grep -Eq ':[[:space:]]+(anewarray|newarray|new|monitorenter)([[:space:]]|$)' "$tmp"/hot; then
    echo 'Unexpected allocation or monitor in per-frame code' >&2
    exit 1
fi
echo 'PASS no allocation or monitor bytecode in frame logic'
