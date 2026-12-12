#!/usr/bin/env bash
set -euo pipefail
base=$(realpath "$1")
tools=$(realpath "$2")
out=$(realpath -m "$3")
stamp=$4
cd "$(dirname "$0")"
build=$(mktemp -d)
trap 'rm -rf "$build"' EXIT
mkdir -p "$build"/{runtime,ext,overlay/extensions}
unzip -p "$base" extensions/berry_foreground_tabs.mpe > "$build/tabs.dex"
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none -source 8 -target 8 -cp "$tools/android.jar" -d "$build/runtime" runtime/hiro/berry/*.java
java -XX:ActiveProcessorCount=3 -Xmx630m -cp "$tools/r8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$tools/java-base.jar" --lib "$tools/android.jar" --output "$build/ext" "$build"/runtime/hiro/berry/*.class
java -Xmx550m -cp "$tools/provider.jar" MergeBerry.java "$build/tabs.dex" "$build/ext/classes.dex" "$build/overlay/extensions/berry_foreground_tabs.mpe"
python3 pack.py "$base" "$build/overlay" "$out" "$stamp"
