#!/bin/bash
set -euo pipefail
src=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
: "${CLI:?Morphe CLI JAR required}" "${R8:?D8/R8 JAR required}"
javac -source 8 -target 8 -Xlint:-options -d "$work" "$src/qa/KnotConfig.java" "$src/DisplaySections.java" "$src/qa/SectionsCheck.java"
java -ea -cp "$work" app.zipper.knot.SectionsCheck
java -cp "$R8" com.android.tools.r8.D8 --min-api 26 --output "$work" "$work/app/zipper/knot/DisplaySections.class"
javac -source 17 -target 17 -Xlint:-options -cp "$CLI" -d "$work" "$src/RewriteSections.java"
java -cp "$CLI:$work" RewriteSections "$1" "$2" "$work/classes.dex"
