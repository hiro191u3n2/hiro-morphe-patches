#!/usr/bin/env bash
set -euo pipefail
# Run from the release directory. KNOT_SRC is the app/zipper/knot package directory in v3.2.0.
: "${KNOT_SRC:?}" "${ANDROID_JAR:?}" "${JAVA_BASE_JAR:?}" "${XPOSED_JAR:?}" "${DEXKIT_JAR:?}" "${FLATBUFFERS_JAR:?}" "${KOTLIN_JAR:?}" "${MORPHE_JAR:?}" "${R8_JAR:?}" "${BASE_MPP:?}"
mkdir -p build/{resolve,extra,cold,order,provider,cdex,odex,pdex}
cp_all="$ANDROID_JAR:$XPOSED_JAR:$DEXKIT_JAR:$FLATBUFFERS_JAR:$KOTLIN_JAR"
compiler=(java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8)
"${compiler[@]}" -cp "$cp_all" -d build/resolve $(find qa/host -name '*.java') "$KNOT_SRC/LineVersion.java" "$KNOT_SRC"/mapping/*.java
"${compiler[@]}" -cp "build/resolve:$cp_all" -d build/extra "$KNOT_SRC/Reflect.java" $(find qa/abi -name '*.java') ../1.0.417/qa/stubs/app/zipper/knot/utils/LineDBUtils.java ../1.0.417/src/runtime/TalkOrder.java ../1.0.424/src/TalkOrderBindings.java
"${compiler[@]}" -cp "build/extra:build/resolve:$cp_all" -d build/cold src/runtime/*.java
"${compiler[@]}" -cp "build/extra:build/resolve:$cp_all" -d build/order src/order/*.java
"${compiler[@]}" -cp "$MORPHE_JAR" -d build/provider src/provider/*.java
for pair in 'cold cdex' 'order odex' 'provider pdex'; do
 read -r part out <<<"$pair"
 java -m jdk.jartool/sun.tools.jar.Main cf build/$part.jar -C build/$part .
 java -Xmx650m -cp "$R8_JAR" com.android.tools.r8.D8 --min-api 26 --lib "$JAVA_BASE_JAR" --lib "$ANDROID_JAR" --classpath "$XPOSED_JAR" --classpath "$MORPHE_JAR" --classpath build/extra --classpath build/resolve --output build/$out build/$part.jar
done
python3 qa/package.py "$BASE_MPP" 1.0.434 "$MORPHE_JAR"
