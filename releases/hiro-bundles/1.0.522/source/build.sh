#!/bin/bash
set -euo pipefail
# $1 previous MPP, $2 tool directory, $3 new MPP, $4 version, $5 timestamp (UTC)
base=$(realpath "$1"); tools=$(realpath "$2"); output=$(realpath -m "$3"); version=$4; stamp=$5
[[ "$base" != "$output" && ! "$base" -ef "$output" ]]
cd "$(dirname "$0")"
export PATH="$tools/bin:$PATH"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp"/{helpers,code,compiled,contracts,patches,provider,badge}
unzip -p "$base" classes.dex >"$tmp/base.dex"
unzip -q "$base" app/hiro/knot/patches/BadgeSupport.class -d "$tmp/badge"
cp="$tools/desktop.jar"
compile() { javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 -proc:none "$@"; }
mapfile -t contracts < <(find stubs -name '*.java' | LC_ALL=C sort)
mapfile -t runtime < <(find src -name '*.java' | LC_ALL=C sort)
mapfile -t providers < <(find provider -name '*.java' | LC_ALL=C sort)
if (( ${#contracts[@]} )); then compile -cp "$tools/android.jar" -d "$tmp/contracts" "${contracts[@]}"; fi
compile -cp "$tools/android.jar:$tmp/contracts" -d "$tmp/compiled" "${runtime[@]}"
compile -cp "$cp:$tmp/badge" -d "$tmp/patches" "${providers[@]}"
d8() { java -XX:ActiveProcessorCount=2 -Xmx380m -cp "$tools/r8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$tools/android.jar" "$@"; }
d8 --classpath "$tmp/contracts" --output "$tmp/code" $(find "$tmp/compiled" -name '*.class'|sort)
d8 --classpath "$cp" --classpath "$tmp/badge" --output "$tmp/provider" $(find "$tmp/patches" -name '*.class'|sort)
javac -encoding UTF-8 -proc:none -cp "$cp" -d "$tmp/helpers" buildtools/*.java
java -Xmx400m -cp "$tmp/helpers:$cp" MergeProvider "$tmp/base.dex" "$tmp/provider/classes.dex" "$tmp/merged.dex"
python3 buildtools/pack.py "$base" "$tmp" "$output" "$version" "$stamp" "$tmp/helpers:$cp"
