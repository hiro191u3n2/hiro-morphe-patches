#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ROBO_CLASSPATH:?Set the classpath to JUnit 4, Robolectric 4.18.1 and its dependencies}"
: "${ANDROID_ALL:?Set Android 17 Robolectric framework jar}"
: "${ROBO_SDK_DIR:?Set the directory containing the matching instrumented Android jars}"
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
mapfile -d '' -t runtime < <(find src/main/java src/linkage -name '*.java' -print0 | sort -z)
mapfile -d '' -t tests < <(find qa -iname '*Test.java' -print0 | sort -z)
opts=(-XX:+UseSerialGC -XX:ActiveProcessorCount=2 -XX:-UsePerfData)
cp="$out:$ROBO_CLASSPATH:$ANDROID_ALL"
java "${opts[@]}" -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -cp "$cp" -d "$out" "${runtime[@]}" "${tests[@]}"
suites=()
for test in "${tests[@]}"; do
    class=$(basename "$test" .java)
    pkg=$(sed -nE 's/^package ([A-Za-z0-9_.]+);/\1/p' "$test")
    class="${pkg:+$pkg.}$class"
    if rg -q 'static void main\(' "$test"; then
        java "${opts[@]}" -cp "$cp" "$class"
    else
        suites+=("$class")
    fi
done
java "${opts[@]}" -Xmx420m --add-opens java.base/java.io=ALL-UNNAMED -Drobolectric.offline=true -Drobolectric.dependency.dir="$ROBO_SDK_DIR" -cp "$cp" org.junit.runner.JUnitCore "${suites[@]}"
