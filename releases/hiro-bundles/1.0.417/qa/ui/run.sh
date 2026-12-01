set -eu
root=${ROBOLECTRIC_TEST_DEPS:?Use the directory containing cp.txt and the Android 15 instrumented jar}
CP=$(cat "$root/cp.txt")
for aar in $(tr ':' '\n' < "$root/cp.txt" | rg '\.aar$'); do
 jar="$root/$(basename "$aar" .aar).jar"
 unzip -p "$aar" classes.jar > "$jar"
 CP="$CP:$jar"
done
sdk="$root/android-all-instrumented-15-robolectric-12650502-i7.jar"
CP="$CP:$sdk:build/runtime:build/stubs:prevwork/stubsclasses:tc/libx.jar"
mkdir -p build/ui
tc/jdk/bin/javac -encoding UTF-8 -cp "tc/android.jar:$CP" -d build/ui qa/ui/app/zipper/knot/*.java qa/ui/app/zipper/knot/utils/*.java qa/ui/PickerUiTest.java
tc/jdk/bin/java -Xmx1g -Drobolectric.offline=true -Drobolectric.dependency.dir="$root" -cp "build/ui:$CP" org.junit.runner.JUnitCore app.zipper.knot.PickerUiTest
