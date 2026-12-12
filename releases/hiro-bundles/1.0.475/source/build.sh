#!/usr/bin/env bash
set -euo pipefail
: "${CLI:?}" "${R8:?}" "${ANDROID_JAR:?}"
src=$(cd "$(dirname "$0")" && pwd)
base=$(realpath "$1")
work=$(realpath -m "$2")
mkdir -p "$work"/{providers,qa,dex,ext,runtime,stubs,badgedex}
javac -encoding UTF-8 -cp "$CLI" -d "$work/qa" "$src"/qa/*.java
java -cp "$work/qa" MakeJavaBase "$work/java-base.jar"
javac -encoding UTF-8 -source 11 -target 11 -Xlint:-options -cp "$CLI" -d "$work/providers" "$src"/providers/*.java
javac -source 11 -target 11 -Xlint:-options -d "$work/stubs" "$src"/stubs/*.java
javac -source 11 -target 11 -Xlint:-options -cp "$work/stubs:$ANDROID_JAR" -d "$work/runtime" "$src"/runtime/*.java
jar cf "$work/providers.jar" -C "$work/providers" .
java -Xmx500m -cp "$R8" com.android.tools.r8.D8 --min-api 26 --lib "$work/java-base.jar" --classpath "$CLI" --output "$work/dex" "$work/providers.jar"
java -Xmx350m -cp "$R8" com.android.tools.r8.D8 --min-api 26 --lib "$ANDROID_JAR" --classpath "$work/stubs" --output "$work/badgedex" "$work/runtime/app/zipper/knot/ui/settings/HiroBadge.class"
cp "$work/badgedex/classes.dex" "$work/ext/knot_hiro_badge.mpe"
unzip -p "$base" classes.dex > "$work/base.dex"
java -Xmx650m -cp "$CLI:$work/qa" MergeKnot "$work/base.dex" "$work/dex/classes.dex" "$work/merged.dex"
python3 "$src/package.py" "$base" "$work" "$3"
