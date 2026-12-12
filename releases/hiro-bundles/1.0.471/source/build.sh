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
mkdir -p "$build"/{patches,runtime,helpers,code,ext} "$ov/extensions"
ln -s "$base" "$build/base.jar"
unzip -p "$base" classes.dex > "$build/base.dex"
unzip -p "$base" extensions/berry_foreground_tabs.mpe > "$build/tabs.dex"
compile() { java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none "$@"; }
d8() { java -XX:ActiveProcessorCount=3 -Xmx630m -cp "$tools/r8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$tools/java-base.jar" --lib "$tools/android.jar" "$@"; }
cp="$tools/provider.jar:$build/base.jar"
compile -source 11 -target 11 -cp "$cp" -d "$build/patches" ForegroundTabsPatch.java QueueBytecode.java QueueManifest.java
tabs=app/hiro/berry/patches/ForegroundTabsPatch.class
q2='app/hiro/berryqueue/patches/BerryMessageQueuePatch$2.class'
q3='app/hiro/berryqueue/patches/BerryMessageQueuePatch$3.class'
(cd "$build/patches" && cp --parents "$tabs" "$q2" "$q3" "$ov/")
d8 --classpath "$tools/provider.jar" --classpath "$build/base.jar" --output "$build/code" "$ov/$tabs" "$ov/$q2" "$ov/$q3"
compile -source 8 -target 8 -cp "$tools/android.jar" -d "$build/runtime" runtime/hiro/berry/*.java
d8 --output "$build/ext" "$build"/runtime/hiro/berry/*.class
compile -cp "$cp" -d "$build/helpers" MergeBerry.java
java -Xmx750m -cp "$cp:$build/helpers" MergeBerry "$build/base.dex" "$build/code/classes.dex" "$ov/classes.dex" "$build/tabs.dex" "$build/ext/classes.dex" "$ov/extensions/berry_foreground_tabs.mpe"
python3 pack.py "$base" "$ov" "$out" "$stamp"
