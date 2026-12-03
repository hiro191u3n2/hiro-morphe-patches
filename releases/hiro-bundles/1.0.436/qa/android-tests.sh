set -euo pipefail
: "${TOOLS:?}" "${ROBO_CP:?}" "${PATCHED_APK:?}"
cp="$(cat "$ROBO_CP"):$TOOLS/monitor-1.8.0.jar:$TOOLS/espresso-idling-resource-3.7.0.jar:$TOOLS/android-all-instrumented-15-robolectric-13954326-i7.jar:build/runtime"
mkdir -p build/tests
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -cp "$TOOLS/android.jar:$cp" -d build/tests qa/VolumeTest.java
java --add-opens java.base/java.io=ALL-UNNAMED -Xmx800m -Dva.apk="$PATCHED_APK" -Drobolectric.offline=true -Drobolectric.dependency.dir="$TOOLS" -cp "build/tests:$cp" org.junit.runner.JUnitCore app.hiro.volumeace.VolumeTest
