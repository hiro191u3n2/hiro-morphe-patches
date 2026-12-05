set -euo pipefail
: "${TOOLS:?}" "${ROBO_CP:?}" "${PATCHED_APK:?}"
sdk_dir="${ROBO_SDK_DIR:-$TOOLS}"
sdk="${TEST_SDK:-35}"
runtime="${RUNTIME_CLASSES:-build/runtime}"
out="${TEST_OUT:-build/tests-$sdk}"
mkdir -p "$out"
case "$sdk" in
  35) platform="$TOOLS/android-all-instrumented-15-robolectric-13954326-i7.jar" ;;
  37) platform="$sdk_dir/android-all-17-robolectric-16653203.jar" ;;
  *) echo "Unsupported verification SDK $sdk" >&2; exit 1 ;;
esac
cp="$(cat "$ROBO_CP"):$TOOLS/monitor-1.8.0.jar:$TOOLS/espresso-idling-resource-3.7.0.jar:$platform:$runtime"
sed "s/manifest=Config.NONE,sdk=35/manifest=Config.NONE,sdk=$sdk/" qa/VolumeTest.java >"$out/VolumeTest.java"
sed "s/manifest=Config.NONE,sdk=37/manifest=Config.NONE,sdk=$sdk/" qa/MonitorEdgeTest.java >"$out/MonitorEdgeTest.java"
java -Xmx160m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -cp "$TOOLS/android.jar:$TOOLS/android-all-instrumented-15-robolectric-13954326-i7.jar:$cp" -d "$out" "$out/VolumeTest.java" "$out/MonitorEdgeTest.java" qa/TestGroup.java
status=0
for group in ${TEST_GROUPS:-core edge sixRealRows blackSurface}; do
java --add-opens java.base/java.io=ALL-UNNAMED -Xmx265m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -Dva.apk="$PATCHED_APK" -Drobolectric.offline=true -Drobolectric.dependency.dir="$sdk_dir" -cp "$out:$cp" TestGroup "$group" || status=1
done
exit "$status"
