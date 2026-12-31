#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_TOOL_OPTIONS="-XX:-UsePerfData -XX:ActiveProcessorCount=2 -Xmx440m"
java com.sun.tools.javac.Main -proc:none -g:none -source 11 -target 11 -encoding UTF-8 -d apiClasses $(find api -name '*.java')
java -cp "d2j/*" com.googlecode.dex2jar.tools.Dex2jarCmd -f -nc -o knot.jar original.apk
