#!/usr/bin/env bash
set -euo pipefail
base=$(realpath "$1")
tools=$(realpath "$2")
out=$(realpath -m "$3")
stamp=$4
cd "$(dirname "$0")"
build=$(mktemp -d)
trap 'rm -rf "$build"' EXIT
ov="$build/overlay"
mkdir -p "$build"/{patches,helpers,code,stubs} "$ov"
ln -s "$base" "$build/base.jar"
unzip -p "$base" classes.dex > "$build/base.dex"
compile() { java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none "$@"; }
d8() { java -XX:ActiveProcessorCount=3 -Xmx630m -cp "$tools/r8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$tools/java-base.jar" --lib "$tools/android.jar" "$@"; }
cp="$tools/provider.jar:$build/base.jar"
compile -source 11 -target 11 -cp "$cp" -d "$build/stubs" shim/*.java
compile -source 11 -target 11 -cp "$build/stubs:$cp" -d "$build/patches" BfCacheRepairPatch.java
compile -source 11 -target 11 -cp "$cp" -d "$build/patches" QueueManifest.java
bf=app/hiro/berrybfcache/patches/BfCacheRepairPatch.class
q3='app/hiro/berryqueue/patches/BerryMessageQueuePatch$3.class'
(cd "$build/patches" && cp --parents "$bf" "$q3" "$ov/")
d8 --classpath "$tools/provider.jar" --classpath "$build/base.jar" --output "$build/code" "$ov/$bf" "$ov/$q3"
compile -cp "$cp" -d "$build/helpers" MergeBerry.java
java -Xmx750m -cp "$cp:$build/helpers" MergeBerry "$build/base.dex" "$build/code/classes.dex" "$ov/classes.dex"
python3 pack.py "$base" "$ov" "$out" "$stamp"
