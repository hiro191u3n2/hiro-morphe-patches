#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_TOOL_OPTIONS="-XX:-UsePerfData -XX:ActiveProcessorCount=2 -Xmx610m"
mkdir -p extracted qa bin
rm -rf hostClasses hostDex
mkdir -p hostClasses hostDex
unzip -oq old.mpp 'app/hiro/knot/patches/*.class' -d extracted
unzip -p old.mpp classes.dex >old.dex
java com.sun.tools.javac.Main -proc:none -encoding UTF-8 -cp morphe.jar -d bin tools/*.java
java com.sun.tools.javac.Main -proc:none -g:none -source 11 -target 11 -encoding UTF-8 -cp morphe.jar:extracted -d hostClasses $(find host -name '*.java'|sort)
java -cp d8.jar com.android.tools.r8.D8 --release --min-api 26 --output hostDex --lib android.jar --classpath morphe.jar --classpath extracted $(find hostClasses -name '*.class' | LC_ALL=C sort)
java -cp bin:morphe.jar Merge old.dex hostDex/classes.dex merged.dex |tee qa/merge.log
