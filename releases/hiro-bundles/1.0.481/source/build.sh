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
mkdir -p "$build"/{patches,helpers,code} "$ov"
ln -s "$base" "$build/base.jar"
unzip -p "$base" classes.dex > "$build/base.dex"
compile() { java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none "$@"; }
d8() { java -XX:ActiveProcessorCount=3 -Xmx630m -cp "$tools/r8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$tools/java-base.jar" --lib "$tools/android.jar" "$@"; }
cp="$tools/provider.jar:$build/base.jar"
compile -source 11 -target 11 -cp "$cp" -d "$build/patches" StartPageBackPatch.java
tabs=app/hiro/berry/patches/StartPageBackPatch.class
(cd "$build/patches" && cp --parents "$tabs" "$ov/")
d8 --classpath "$tools/provider.jar" --classpath "$build/base.jar" --output "$build/code" "$ov/$tabs"
compile -cp "$cp" -d "$build/helpers" MergeBerry.java
java -Xmx750m -cp "$cp:$build/helpers" MergeBerry "$build/base.dex" "$build/code/classes.dex" "$ov/classes.dex"
mkdir -p "$build"/{runtime,extension} "$ov/extensions" "$ov/META-INF/hiro-publication"
compile -source 8 -target 8 -cp "$tools/android.jar" -d "$build/runtime" StartPageHistory.java
d8 --output "$build/extension" "$build/runtime"/hiro/berry/StartPageHistory.class
cp "$build/extension/classes.dex" "$ov/extensions/berry_start_back.mpe"
compile -cp "$cp" -d "$build/helpers" BundleCatalog.java
java -cp "$build/helpers:$ov:$cp" BundleCatalog "$base" > "$build/base.tsv"
cmp "$build/base.tsv" <(unzip -p "$base" META-INF/hiro-publication/manager-catalog.tsv)
python3 pack.py "$base" "$ov" "$out" "$stamp"
java -cp "$build/helpers:$cp" BundleCatalog "$out" > "$build/final.tsv"
cmp "$build/final.tsv" <(unzip -p "$out" META-INF/hiro-publication/manager-catalog.tsv)
