#!/usr/bin/env bash
# Host-only behavioral tests, no Android services or network needed.
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
if [[ -n ${JAVA_HOME:-} ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
javac --release 11 -encoding UTF-8 -Xlint:all -Werror -proc:none -d "$work" \
    stubs/com/mxtech/{media,videoplayer}/*.java runtime/{DisplayRate,Seek,OpenVideo}.java \
    tests/overlayextra/android/{view,widget}/*.java tests/android/{os,net,view}/*.java tests/PlaybackTest.java
java -ea -cp "$work" app.hiro.mxplay.PlaybackTest
