#!/bin/bash
set -euo pipefail
: "${MORPHE_CLI:?Set MORPHE_CLI to the Morphe CLI fat jar containing dexlib2}"
: "${AAPT2:=aapt2}"
if [[ $# != 2 ]]; then echo "Usage: $0 ORIGINAL_BASE.apk PATCHED.apk" >&2; exit 2; fi
original=$(realpath "$1"); patched=$(realpath "$2")
MORPHE_CLI=$(realpath "$MORPHE_CLI")
export AAPT2 MORPHE_CLI PYTHONDONTWRITEBYTECODE=1
cd "$(dirname "$0")"
QA_CLASSES=$(mktemp -d); export QA_CLASSES
trap 'rm -rf "$QA_CLASSES"' EXIT
java -XX:+UseSerialGC -Xmx96m -m jdk.compiler/com.sun.tools.javac.Main -cp "$MORPHE_CLI" -d "$QA_CLASSES" Scan.java
python3 test_home.py "$original" "$patched"
python3 test_strip.py "$original" "$patched"
python3 test_preserved.py "$original" "$patched"
