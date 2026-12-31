#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_TOOL_OPTIONS="-XX:-UsePerfData -XX:ActiveProcessorCount=2 -Xmx480m"
rm -rf runtimeClasses runtimeDex
mkdir -p runtimeClasses runtimeDex
java com.sun.tools.javac.Main -proc:none -g:none -source 11 -target 11 -encoding UTF-8 -cp "knot.jar:apiClasses:android.jar" -d runtimeClasses $(find "${RUNTIME:-runtime}" -name '*.java' |LC_ALL=C sort)
java -cp d8.jar com.android.tools.r8.D8 --release --min-api 26 --output runtimeDex --lib android.jar --classpath knot.jar --classpath apiClasses $(find runtimeClasses -name '*.class' | LC_ALL=C sort)
