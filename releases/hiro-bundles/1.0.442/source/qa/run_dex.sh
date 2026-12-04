#!/bin/bash
set -eu
: "${MORPHE_CLI:?Set MORPHE_CLI to the fat Morphe CLI jar}"
[ $# = 2 ] || { echo "Usage: $0 stock-base.apk patched.apk" >&2; exit 2; }
MORPHE_CLI=$(realpath "$MORPHE_CLI");export MORPHE_CLI PYTHONDONTWRITEBYTECODE=1
stock=$(realpath "$1");patched=$(realpath "$2")
cd "$(dirname "$0")"
QA_CLASSES=$(mktemp -d);export QA_CLASSES
trap 'rm -rf "$QA_CLASSES"' EXIT
java -XX:+UseSerialGC -Xmx96m -m jdk.compiler/com.sun.tools.javac.Main -cp "$MORPHE_CLI" -d "$QA_CLASSES" Scan.java
python3 test_week.py "$stock" "$patched"
python3 test_entry.py "$stock" "$patched"
