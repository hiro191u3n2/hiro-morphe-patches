#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
javac --release 11 -encoding UTF-8 -proc:none -d "$tmp" stubs/com/mxtech/{media,videoplayer}/*.java \
    runtime/DisplayRate.java tests/overlayextra/android/{view,widget}/*.java tests/android/{os,net,view}/*.java tests/frameextra/DisplayReadyTest.java
java -ea -cp "$tmp" app.hiro.mxplay.DisplayReadyTest
