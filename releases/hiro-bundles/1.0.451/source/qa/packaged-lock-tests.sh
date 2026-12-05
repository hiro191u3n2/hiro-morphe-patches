set -euo pipefail
# ENJARIFY_PATH points at Storyyeller/enjarify revision 6364dfb30f7862873b84ec5fad1d1286c526ba0b.
: "${TOOLS:?}" "${ROBO_CP:?}" "${ROBO_SDK_DIR:?}" "${ENJARIFY_PATH:?}" "${PATCHED_APK:?}"
out="${LOCK_TEST_OUT:-build/packaged-lock-test}"
mkdir -p "$out" "${LOCK_TEST_TMP:-$out/tmp}"
PYTHONPATH="$ENJARIFY_PATH" python3 -m enjarify.main --fast -f -o "$out/apk.jar" "$PATCHED_APK" > "$out/translation.log" 2>&1
grep -E 'classes translated successfully, 0 classes had errors' "$out/translation.log"
sdkjar="$ROBO_SDK_DIR/android-all-17-robolectric-16653203.jar"
cp="$out/apk.jar:$(cat "$ROBO_CP"):$TOOLS/monitor-1.8.0.jar:$TOOLS/espresso-idling-resource-3.7.0.jar:$sdkjar"
test_files=(qa/Packaged*Test.java)
classes=()
for file in "${test_files[@]}"; do
    classes+=("app.hiro.volumeace.qa.$(basename "$file" .java)")
done
java -Xmx170m -XX:ActiveProcessorCount=2 -m jdk.compiler/com.sun.tools.javac.Main -cp "$cp" -d "$out" "${test_files[@]}"
java -Djava.io.tmpdir="${LOCK_TEST_TMP:-$out/tmp}" --add-opens java.base/java.io=ALL-UNNAMED -Xmx265m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -Dva.apk="$PATCHED_APK" -Drobolectric.offline=true -Drobolectric.dependency.dir="$ROBO_SDK_DIR" -cp "$out:$cp" org.junit.runner.JUnitCore "${classes[@]}"
