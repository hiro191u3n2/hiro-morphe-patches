#!/usr/bin/env bash
# Exercise MX's seek thresholds and completion ordering without starting native decoder threads.
set -euo pipefail
cd "$(dirname "$0")/../.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
if [[ -n ${JAVA_HOME:-} ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
javac --release 11 -encoding UTF-8 -Xlint:all -Werror -proc:none -d "$work" \
  stubs/com/mxtech/{media,videoplayer}/*.java runtime/Seek.java \
  tests/overlayextra/android/{view,widget}/*.java tests/android/{os,net,view}/*.java tests/seekextra/SeekTest.java
java -ea -cp "$work" app.hiro.mxplay.SeekTest
