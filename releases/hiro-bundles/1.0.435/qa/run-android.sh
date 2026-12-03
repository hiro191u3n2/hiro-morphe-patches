set -eu
source env.sh
b=next/build
mkdir -p "$b/tests" "$b/testsrc/app/zipper/knot/utils"
export K KNOT
python next/qa/stock-locale.py
CP="$(cat "$W/qa/cp.txt"):$T/monitor-1.8.0.jar:$T/espresso-idling-resource-3.7.0.jar:$T/android-all-instrumented-15-robolectric-13954326-i7.jar:$X:$b/runtime:$b/header:$b/abi:build/cold:build/resolve:$W/build/abi"
java -m jdk.compiler/com.sun.tools.javac.Main -cp "$T/android.jar:$CP" -d "$b/tests" $(find "$b/testsrc" next/qa/tests -name '*.java')
java --add-opens java.base/java.io=ALL-UNNAMED -Xmx900m -Dknot.original="$KNOT" -Drobolectric.offline=true -Drobolectric.dependency.dir="$T" -cp "$b/tests:$CP" org.junit.runner.JUnitCore app.zipper.knot.HomeHeaderTest app.zipper.knot.HomeRowsTest app.zipper.knot.LocaleTest
