#!/bin/bash
set -euo pipefail
jar=$(realpath "${1:?Morphe provider.jar}")
apk=$(realpath "${2:?patched APK}")
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
javac -proc:none -cp "$jar" -d "$tmp" "$(dirname "$0")/RgbDexCheck.java"
java -cp "$tmp:$jar" RgbDexCheck "$apk"
