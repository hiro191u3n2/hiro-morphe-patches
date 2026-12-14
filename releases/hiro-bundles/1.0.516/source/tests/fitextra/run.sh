#!/usr/bin/env bash
# Run standalone or pass provider.jar, a Hiro MPP and the stock or patched base APK.
set -euo pipefail
here=$(realpath "$(dirname "$0")")
src=$(dirname "$here")
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cat > "$work/Build.java" <<'JAVA'
package android.os;
public class Build {
    public static String MODEL="SM-S948Q";
    public static class VERSION {public static int SDK_INT=37;}
}
JAVA
cat > "$work/ActivityScreen.java" <<'JAVA'
package com.mxtech.videoplayer;
public class ActivityScreen {
    public int o2,p2;
    public class Controller {public byte R;}
    public class Handler {
        public int cancelled,code;
        public void removeMessages(int what){code=what;cancelled++;}
    }
    public Controller i0=new Controller();
    public Handler b0=new Handler();
}
JAVA
runtime="$src/QualityFit.java"
if [[ ! -f "$runtime" ]]; then
    src=$(dirname "$src")
    runtime="$src/runtime/QualityFit.java"
fi
javac --release 11 -encoding UTF-8 -proc:none -d "$work" "$work"/*.java "$runtime" "$here/FitTest.java"
java -ea -cp "$work" app.hiro.mxplay.FitTest
if [[ $# -ge 3 ]]; then
    cpq="$work:$1:$2"
    javac --release 11 -encoding UTF-8 -proc:none -cp "$cpq" -d "$work" "$src/FitHooks.java" "$here/FitDexTest.java"
    # With a fourth argument, verify the injected code in a rebuilt APK directly.
    java -ea -Xmx512m -cp "$cpq" app.hiro.mxplay.patches.FitDexTest "${@:3}"
fi
