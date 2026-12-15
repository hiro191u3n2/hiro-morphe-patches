#!/bin/bash
set -euo pipefail
# Arguments: source MPP, directory with android.jar, r8.jar and desktop.jar, output path, version, UTC timestamp
base=$(realpath "$1"); tools=$(realpath "$2"); output=$(realpath -m "$3"); version=$4; stamp=$5
cd "$(dirname "$0")"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp"/{helpers,code,compiled,contracts}
unzip -p "$base" extensions/knot_call_audio.mpe >"$tmp/base.dex"
cp="$tools/desktop.jar"
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 -proc:none -d "$tmp/contracts" stubs/*.java
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 -proc:none -cp "$tools/android.jar:$tmp/contracts" -d "$tmp/compiled" src/*.java
java -Xmx380m -cp "$tools/r8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$tools/android.jar" --classpath "$tmp/contracts" --output "$tmp/code" $(find "$tmp/compiled" -name '*.class' |sort)
javac -encoding UTF-8 -proc:none -cp "$cp" -d "$tmp/helpers" buildtools/*.java
java -Xmx320m -cp "$tmp/helpers:$cp" MergeAudio "$tmp/base.dex" "$tmp/code/classes.dex" "$tmp/merged.dex"
python3 buildtools/pack.py "$base" "$tmp" "$output" "$version" "$stamp" "$tmp/helpers:$cp"
