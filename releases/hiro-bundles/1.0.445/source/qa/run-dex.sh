#!/usr/bin/env bash
set -euo pipefail
qa_root=$(cd "$(dirname "$0")" && pwd)
: "${MORPHE_CLI:?Path to Morphe CLI containing dexlib2}"
: "${INPUT_BASE:?Original, unpatched APK}"
: "${WEATHER_APK:?APK with card patch applied}"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -cp "$MORPHE_CLI" -d "$tmp" "$qa_root/SunsetDexAudit.java"
java -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -XX:-UsePerfData -Xmx600m -cp "$MORPHE_CLI:$tmp" SunsetDexAudit "$INPUT_BASE" "$WEATHER_APK"
