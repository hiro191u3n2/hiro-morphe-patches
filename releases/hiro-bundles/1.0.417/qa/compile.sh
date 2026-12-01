set -eu
tc/jdk/bin/javac --release 11 -encoding UTF-8 -cp tc/morphe.jar -d build/provider src/provider/*.java
tc/jdk/bin/jar cf build/provider.jar -C build/provider .
tc/jdk/bin/javac --release 11 -cp tc/android.jar -d build/stubs qa/stubs/app/zipper/knot/*.java qa/stubs/app/zipper/knot/utils/*.java
tc/jdk/bin/javac --release 11 -encoding UTF-8 -cp tc/android.jar:tc/libx.jar:build/stubs:prevwork/stubsclasses -d build/runtime src/runtime/*.java
tc/jdk/bin/jar cf build/runtime.jar -C build/runtime .
java -cp tc/r8.jar com.android.tools.r8.D8 --min-api 26 --lib tc/jdk --classpath tc/morphe.jar --output build/prdex build/provider.jar
java -cp tc/r8.jar com.android.tools.r8.D8 --min-api 26 --lib tc/jdk --classpath build/stubs --classpath prevwork/stubsclasses --classpath tc/libx.jar --classpath tc/android.jar --output build/rtdex build/runtime.jar
