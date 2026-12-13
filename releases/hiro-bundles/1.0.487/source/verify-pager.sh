#!/usr/bin/env bash
set -euo pipefail
apk=$(realpath "$1")
out=$(realpath -m "$2")
fixed=$3
: "${PROVIDER_JAR:?Set PROVIDER_JAR to the absolute path to the Morphe provider jar}"
mkdir -p "$out"
cd "$(dirname "$0")"
javac -proc:none -cp "$PROVIDER_JAR" -d "$out" PagerSlice.java
java -Xmx750m -cp "$out:$PROVIDER_JAR" PagerSlice "$apk" "$out/pager.dex"
python3 -m enjarify.main -f "$out/pager.dex" -o "$out/pager.jar"
javac -proc:none -cp "$out/pager.jar" -d "$out" PagerCheck.java
java -cp "$out:$out/pager.jar" PagerCheck "$fixed" "$fixed"
