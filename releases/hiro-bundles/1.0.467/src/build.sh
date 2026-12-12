#!/bin/bash
set -euo pipefail
: "${CLI:?Morphe Desktop JAR}" "${R8:?R8 JAR}"
src=$(cd "$(dirname "$0")" && pwd)
base=$(realpath "$1")
work=$(realpath -m "$2")
mkdir -p "$work"/{providers,qa,dex,ext,assets,runtime,stubs,fcmdex}
javac -encoding UTF-8 -cp "$CLI" -d "$work/qa" "$src"/qa/*.java
java -cp "$work/qa" MakeJavaBase "$work/java-base.jar"
javac -encoding UTF-8 -source 11 -target 11 -Xlint:-options -cp "$CLI" -d "$work/providers" "$src"/providers/*.java
javac -source 11 -target 11 -Xlint:-options -d "$work/stubs" "$src"/stubs/*.java
javac -source 11 -target 11 -Xlint:-options -cp "$work/stubs" -d "$work/runtime" "$src"/runtime/FcmDispatchCompat.java
jar cf "$work/providers.jar" -C "$work/providers" .
java -Xmx550m -cp "$R8" com.android.tools.r8.D8 --min-api 26 --lib "$work/java-base.jar" --classpath "$CLI" --output "$work/dex" "$work/providers.jar"
java -Xmx350m -cp "$R8" com.android.tools.r8.D8 --min-api 26 --lib "$work/java-base.jar" --classpath "$work/stubs" --output "$work/fcmdex" "$work/runtime/app/zipper/knot/FcmDispatchCompat.class"
cp "$work/fcmdex/classes.dex" "$work/ext/knot_fcm_dispatch.mpe"
unzip -qo "$base" 'extensions/knot*' classes.dex -d "$work/assets"
bash "$src/sections/build.sh" "$work/assets/extensions" "$work/ext"
: "${KNOT_CLASSES:?Knot 3.3.0 host mapping classes}"
mkdir -p "$work/table" "$work/tabledex"
javac -source 11 -target 11 -Xlint:-options -cp "$KNOT_CLASSES" -d "$work/table" "$src/runtime/VerifiedTable33.java" "$src/MappingCheck.java"
java -cp "$work/table:$KNOT_CLASSES" app.zipper.knot.mapping.MappingCheck "$src/line-26.19.2.tsv"
java -Xmx350m -cp "$R8" com.android.tools.r8.D8 --min-api 26 --lib "$work/java-base.jar" --classpath "$KNOT_CLASSES" --output "$work/tabledex" "$work/table/app/zipper/knot/VerifiedTable33.class"
java -cp "$CLI:$work/qa" Merge "$work/assets/extensions/knot_cold_start.mpe" "$work/tabledex/classes.dex" "$work/ext/knot_cold_start.mpe"
java -Xmx650m -cp "$CLI:$work/qa" MergeKnot "$work/assets/classes.dex" "$work/dex/classes.dex" "$work/merged.dex"
python3 "$src/package.py" "$base" "$work"
