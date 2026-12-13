#!/bin/bash
set -euo pipefail
# First compile production classes and extension into build/{runtime,patch}, extensions.
# Usage from shared: bash tests/run.sh path/to/repo/releases/tiktok-link-direct102/src path/to/desktop.jar path/to/apk
src=$1
provider=$2
apk=$3
mkdir -p build/tests
cp -r "$src/test-stubs/." build/test-stubs/
sed -i 's/ eY()/ hZ()/' build/test-stubs/com/ss/android/ugc/aweme/detail/ui/saf/DetailSafRootFragment.java
sed -i '/String getScheme()/i \    public String getEncodedAuthority(){return authority();} public String getLastPathSegment(){String path=getPath().replaceFirst("/+$","");return path.substring(path.lastIndexOf("/")+1);}' build/test-stubs/android/net/Uri.java
sed -i '/^public class Intent {/a \    private String mime; public String getType(){return mime;} public String getDataString(){return data==null?null:data.toString();} public Intent setDataAndType(android.net.Uri v,String type){data=v;mime=type;return this;}' build/test-stubs/android/content/Intent.java
cp="$provider:build/patch:build/tests:build/runtime"
javac -encoding UTF-8 -cp "$cp" -d build/tests $(find build/test-stubs "$src/test-runtime" -name '*.java') tests/*.java
java -Xmx220m -cp "$cp" Shared4813Check "$apk" extensions/hiro_tiktok_link_direct4813.mpe
java -Xmx100m -cp "$cp" app.hiro.tiktoklink.runtime.SharedLinkExitHostTest
java -Xmx175m -cp "$cp" Link4813Routes "$apk" build/check.dex
java -Xmx100m -cp "$cp" PlainLinkCheck
