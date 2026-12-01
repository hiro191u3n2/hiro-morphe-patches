set -eu
cp=build/runtime:prevwork/stubsclasses:tc/libx.jar:tc/android.jar:tc/kotlinc/lib/kotlin-stdlib.jar:tc/kotlinc/lib/kotlinx-coroutines-core-jvm.jar
tc/jdk/bin/javac --release 11 -cp "$cp" -d build/test qa/host/app/zipper/knot/utils/*.java qa/host/app/zipper/knot/*.java qa/FlowTest.java qa/CallPolicyTest.java src/runtime/CallRingPolicy.java
java -cp build/test:"$cp" app.zipper.knot.FlowTest
java -cp build/test:"$cp" app.zipper.knot.CallPolicyTest
