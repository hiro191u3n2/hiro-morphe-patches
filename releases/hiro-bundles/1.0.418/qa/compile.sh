set -eu
framework=${ANDROID_JAR:-/dev/shm/hiro-picker-mvn/android-all-instrumented-15-robolectric-12650502-i7.jar}
androidcp=$framework:tc/android.jar
if [ -f /dev/shm/hiro-picker-mvn/cp.txt ]; then androidcp=$androidcp:$(cat /dev/shm/hiro-picker-mvn/cp.txt); fi
tc/jdk/bin/javac --release 11 -encoding UTF-8 -cp tc/morphe.jar -d build/provider src/provider/*.java
tc/jdk/bin/jar cf build/provider.jar -C build/provider .
tc/jdk/bin/javac --release 11 -cp $androidcp -d build/stubs qa/stubs/app/zipper/knot/*.java qa/stubs/app/zipper/knot/utils/*.java
tc/jdk/bin/javac --release 11 -encoding UTF-8 -cp $androidcp:tc/libx.jar:build/stubs:prevwork/stubsclasses -d build/runtime src/runtime/*.java
tc/jdk/bin/jar cf build/runtime.jar -C build/runtime .
java -cp tc/r8.jar com.android.tools.r8.D8 --min-api 26 --lib tc/jdk --classpath tc/morphe.jar --output build/prdex build/provider.jar
java -cp tc/r8.jar com.android.tools.r8.D8 --min-api 26 --lib tc/jdk --classpath build/stubs --classpath prevwork/stubsclasses --classpath tc/libx.jar --classpath "$framework" --output build/rtdex build/runtime.jar
