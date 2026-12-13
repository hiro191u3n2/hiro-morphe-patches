#!/bin/bash
# Args: MX Pro 1.93.4 APK with resources, Robolectric dependencies root.
# deps/libs includes JUnit 4.13.2, Robolectric 4.18.1 and dependencies.
# deps/compile/android-all.jar is the compile jar, deps/sdk holds offline API 36 and 37 artifacts.
set -euo pipefail
apk=$(realpath "$1")
deps=$(realpath "$2")
src=$(realpath "$(dirname "$0")/..")
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cd "$work"
mkdir -p unit/com/android/tools
cat >unit/AndroidManifest.xml <<'EOX'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.mxtech.videoplayer.pro" android:versionCode="2001002584" android:versionName="1.93.4">
    <uses-sdk android:minSdkVersion="21" android:targetSdkVersion="37" />
    <application android:label="MX"/>
</manifest>
EOX
printf 'android_resource_apk=%s\nandroid_merged_manifest=%s\nandroid_custom_package=com.mxtech.videoplayer.pro\n' "$apk" "$PWD/unit/AndroidManifest.xml" > unit/com/android/tools/test_config.properties
jars=("$deps"/libs/*.jar "$deps"/compile/android-all.jar)
cp=$(IFS=:; echo "${jars[*]}")
javac -encoding UTF-8 -proc:none -d unit -cp "$cp" "$src/TopBar.java" "$src/tests/MxInsetsTest.java"
java -Xmx1100m -XX:ActiveProcessorCount=2 -Drobolectric.offline=true -Drobolectric.dependency.dir="$deps/sdk" -cp "unit:$cp" org.junit.runner.JUnitCore hiro.test.MxInsetsTest
