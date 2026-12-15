#!/bin/bash
set -euo pipefail
base=$(realpath "$1"); tools=$(realpath "$2"); output=$(realpath -m "$3"); version=$4; stamp=$5
cd "$(dirname "$0")"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp"/{helpers,code,compiled,patches,provider}
unzip -p "$base" classes.dex >"$tmp/base.dex"
cp="$tools/desktop.jar"
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 -proc:none -cp "$tools/android.jar" -d "$tmp/compiled" src/*.java
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 -proc:none -cp "$cp" -d "$tmp/patches" patches/*.java
d8() { java -XX:ActiveProcessorCount=2 -Xmx380m -cp "$tools/r8.jar" com.android.tools.r8.D8 --lib "$tools/android.jar" "$@"; }
d8 --min-api 23 --output "$tmp/code" $(find "$tmp/compiled" -name '*.class'|sort)
d8 --min-api 26 --classpath "$cp" --output "$tmp/provider" $(find "$tmp/patches" -name '*.class'|sort)
javac -encoding UTF-8 -proc:none -cp "$cp" -d "$tmp/helpers" buildtools/*.java
java -Xmx400m -cp "$tmp/helpers:$cp" MergeProvider "$tmp/base.dex" "$tmp/provider/classes.dex" "$tmp/merged.dex"
python3 buildtools/pack.py "$base" "$tmp" "$output" "$version" "$stamp" "$tmp/helpers:$cp"
