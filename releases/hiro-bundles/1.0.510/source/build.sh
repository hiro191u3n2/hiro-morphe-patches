#!/bin/bash
set -euo pipefail
base=$(realpath "$1")
tools=$(realpath "$2")
asset=$(realpath -m "$3")
stamp=$4
cd "$(dirname "$0")"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work"/{helpers,code,runtime,overlay/extensions,app}
unzip -p "$base" classes.dex > "$work/base.dex"
cp="$tools/provider.jar"
asm="$tools/dex-tools-v2.4/lib/asm-9.5.jar"
javac --release 8 -encoding UTF-8 -proc:none -cp "$tools/android.jar" -d "$work/app" runtime/*.java
javac --release 8 -encoding UTF-8 -proc:none -cp "$cp" -d "$work/overlay" provider/*.java
javac -encoding UTF-8 -proc:none -cp "$cp:$asm" -d "$work/helpers" buildtools/*.java
java -cp "$work/helpers:$cp:$asm" Route458 route "$base" "$work/overlay"
d8=(java -XX:ActiveProcessorCount=3 -Xmx500m -cp "$tools/r8.jar" com.android.tools.r8.D8 --release --min-api 26)
"${d8[@]}" --lib "$tools/android.jar" --output "$work/runtime" "$work/app/app/hiro/oneback/runtime/"*.class
cp "$work/runtime/classes.dex" "$work/overlay/extensions/instagram458.mpe"
"${d8[@]}" --lib "$tools/java-base.jar" --lib "$tools/android.jar" --classpath "$cp" --output "$work/code" $(find "$work/overlay" -name '*.class' | sort)
java -Xmx750m -cp "$work/helpers:$cp" Merge458 "$work/base.dex" "$work/code/classes.dex" "$work/overlay/classes.dex"
python3 pack.py "$base" "$work/overlay" "$asset" "$stamp"
