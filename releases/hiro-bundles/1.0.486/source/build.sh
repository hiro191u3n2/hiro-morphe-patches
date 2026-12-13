#!/usr/bin/env bash
set -euo pipefail
base=$(realpath "$1")
tools=$(realpath "$2")
out=$(realpath -m "$3")
stamp=$4
cd "$(dirname "$0")"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work"/{helpers,code,overlay/extensions,runtime,dex}
javac -encoding UTF-8 -proc:none --release 8 -cp "$tools/android.jar" -d "$work/runtime" FeedPosition.java
java -Xmx450m -cp "$tools/r8.jar" com.android.tools.r8.D8 --min-api 23 --lib "$tools/android.jar" --output "$work/dex" "$work/runtime/app/hiro/tiktokfeed/runtime/FeedPosition.class"
cp "$work/dex/classes.dex" "$work/overlay/extensions/hiro_tiktok_feed_position.mpe"
unzip -p "$base" classes.dex > "$work/base.dex"
cp="$tools/provider.jar"
javac -encoding UTF-8 -proc:none --release 11 -cp "$cp" -d "$work/overlay" FeedFlickerPatch.java
java -Xmx600m -cp "$tools/r8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$JAVA_HOME" --lib "$tools/android.jar" --classpath "$cp" --output "$work/code" "$work/overlay/app/hiro/tiktokfeed/patches/"*.class
javac -encoding UTF-8 -proc:none -cp "$cp" -d "$work/helpers" MergeQueue.java BundleCatalog.java
java -Xmx750m -cp "$work/helpers:$cp" MergeQueue "$work/base.dex" "$work/code/classes.dex" "$work/overlay/classes.dex"
python3 pack.py "$base" "$work/overlay" "$out" "$stamp"
java -cp "$work/helpers:$cp" BundleCatalog "$out" > "$work/actual.tsv"
cmp "$work/actual.tsv" <(unzip -p "$out" META-INF/hiro-publication/manager-catalog.tsv)
