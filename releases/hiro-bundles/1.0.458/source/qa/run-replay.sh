#!/usr/bin/env bash
# Replay the supplied APK's converted code and synthetic SMS/notification inputs on API 37.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ENJARIFY_DIR:?Set ENJARIFY_DIR to google/enjarify at 6364dfb30f7862873b84ec5fad1d1286c526ba0b}"
: "${ROBO_CLASSPATH:?Set JUnit 4, Robolectric and ASM classpath}" "${ANDROID_ALL:?Android 17 framework}" "${ROBO_SDK_DIR:?Android instrumented jars}"
if (( $# != 1 )); then echo "Usage: qa/run-replay.sh patched.apk" >&2; exit 2; fi
input=$(realpath "$1")
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
mkdir "$out/classes"
PYTHONPATH="$ENJARIFY_DIR" python3 -O -m enjarify.main "$input" -o "$out/application.jar"
cp="$out/classes:$ROBO_CLASSPATH:$ANDROID_ALL"
opts=(-XX:+UseSerialGC -XX:ActiveProcessorCount=2 -XX:-UsePerfData)
java "${opts[@]}" -m jdk.compiler/com.sun.tools.javac.Main -cp "$cp" -d "$out/classes" qa/replay/*.java qa/RebindReplay.java
java "${opts[@]}" -cp "$cp" FixtureJar "$out/application.jar" "$out/fixtures.jar"
# Translated Android framework call sites lack JVM stack map frames. DEX validation
# is performed on the unconverted signed output by qa/apply.sh.
java -Dsource.apk="$input" -Xverify:none "${opts[@]}" --add-opens java.base/java.io=ALL-UNNAMED -Xmx450m -Drobolectric.offline=true -Drobolectric.dependency.dir="$ROBO_SDK_DIR" -cp "$cp:$out/fixtures.jar:$out/application.jar" org.junit.runner.JUnitCore SmsReplay QueueReplay ActionReplay RebindReplay ColdListenerReplay SmsFormatReplay OwnActionReplay RemovedReplay OrderReplay ModeReplay ColdArrivalReplay LateActionsReplay HistoryReplay ConversationReplay GrantReplay NotificationSequenceReplay BlockedNotificationReplay SettingsRulesReplay SettingsRaceReplay SmsInvariantReplay SmsRoleReplay ColdRevisionReplay AuthenticatedActionReplay WorkerSettingsReplay UnknownOriginReplay

# Run WorkManager, Room, SQLite, and the serial queue without replacing enqueue or the database.
java -Xverify:none "${opts[@]}" --add-opens java.base/java.io=ALL-UNNAMED -Xmx450m -Drobolectric.offline=true -Drobolectric.dependency.dir="$ROBO_SDK_DIR" -cp "$cp:$out/application.jar" org.junit.runner.JUnitCore WorkCommitReplay BootReplay
