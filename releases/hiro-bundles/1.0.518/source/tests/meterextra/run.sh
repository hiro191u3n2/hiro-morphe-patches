#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
javac -proc:none --release 8 -Xlint:-options -encoding UTF-8 -d "$tmp" "$here"/../../quality/QualityMeter.java "$here"/MeterTest.java
java -cp "$tmp" app.hiro.mxplay.MeterTest
javap -p -c -classpath "$tmp" app.hiro.mxplay.QualityMeter > "$tmp"/code
sed -n '/^  void reset(/,/^  private static java.lang.String rate(/p' "$tmp"/code > "$tmp"/hot
grep -q 'void record(' "$tmp"/hot
if grep -Eq 'synchronized|:[[:space:]]+(anewarray|newarray|new|monitorenter|invokeinterface|invokedynamic)([[:space:]]|$)' "$tmp"/hot; then
    echo 'Unexpected allocation, dynamic dispatch or monitor on the swap path' >&2
    exit 1
fi
echo 'PASS meter swap path has no allocations or locks'
