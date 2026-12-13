#!/usr/bin/env bash
set -euo pipefail
jar=$(realpath "$1")
shift
test "$#" -gt 0
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
javac -proc:none -cp "$jar" -d "$tmp" "$(dirname "$0")/QualityDexCheck.java"
java -Xmx420m -cp "$tmp:$jar" QualityDexCheck "$@"
