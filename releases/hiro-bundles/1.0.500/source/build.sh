#!/usr/bin/env bash
set -euo pipefail
base=$(realpath "$1")
tools=$(realpath "$2")
output=$(realpath -m "$3")
version=$4
stamp=$5
cd "$(dirname "$0")"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp"/{helpers,code,overlay}
unzip -p "$base" classes.dex >"$tmp/base.dex"
cp="$tools/desktop.jar"
ln -s "$base" "$tmp/base.jar"
javac -J-Djava.home="$JAVA_HOME" --release 11 -encoding UTF-8 -proc:none -cp "$cp:$base" -d "$tmp/overlay" TikTokManifest4813.java TikTok4813LegacyPatches.java
java -Xmx420m -cp "$tools/r8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$JAVA_HOME" --lib "$tools/android.jar" --classpath "$cp" --classpath "$tmp/base.jar" --output "$tmp/code" $(find "$tmp/overlay" -name '*.class' |sort)
javac -encoding UTF-8 -proc:none -cp "$cp" -d "$tmp/helpers" MergeQueue.java BundleCatalog.java SingleTikTokVersion.java
mkdir -p "$tmp/overlay/extensions"
unzip -p "$base" extensions/hiro_tiktok4753.mpe > "$tmp/display.dex"
java -Xmx520m -cp "$tmp/helpers:$cp" MergeQueue "$tmp/base.dex" "$tmp/code/classes.dex" "$tmp/overlay/classes.dex" "$tmp/display.dex" "$tmp/overlay/extensions/hiro_tiktok4753.mpe"
python3 pack.py "$base" "$tmp/overlay" "$output" "$version" "$stamp" "$tmp/helpers:$cp"
java -Xmx220m -cp "$tmp/helpers:$cp" SingleTikTokVersion "$output" 48.1.3 10 8
