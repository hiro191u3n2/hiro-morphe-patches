#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
w=$(mktemp -d)
trap 'rm -rf "$w"' EXIT
cat > "$w/FFPlayer.java" <<'JAVA'
package com.mxtech.media;
public final class FFPlayer {
    public static int calls;
    public static long getCodec(String mime) {
        ++calls;
        switch(mime) {
            case "video/avc": return 1L;
            case "video/hevc": return 1L << 45;
            case "audio/aac": return 1L << 49;
            default: return 0L;
        }
    }
}
JAVA
cat > "$w/Test.java" <<'JAVA'
import app.hiro.mxplay.OpenVideo;
import com.mxtech.media.FFPlayer;
import java.util.HashMap;

public final class Test {
    public static void main(String[] args) {
        HashMap<String,Long> lookup = OpenVideo.codecScan();
        for(int i=0; i<10; ++i) {
            assert OpenVideo.codecId(lookup,new String("video/avc"))==1;
            assert OpenVideo.codecId(lookup,"video/hevc")==1L<<45;
            assert OpenVideo.codecId(lookup,"audio/aac")==1L<<49;
        }
        assert FFPlayer.calls==3;
        assert OpenVideo.codecId(lookup,"video/AVC")==0;
        assert OpenVideo.codecId(lookup,"video/AVC")==0;
        assert FFPlayer.calls==5;
        assert OpenVideo.codecId(OpenVideo.codecScan(),"video/avc")==1;
        assert FFPlayer.calls==6;
        System.out.println("PASS 30 repeated positive lookups -> 3 calls; unknown MIME rechecked; fresh scan isolated");
    }
}
JAVA
javac --release 11 -encoding UTF-8 -proc:none -d "$w" runtime/OpenVideo.java tests/android/{os,net}/*.java "$w"/{FFPlayer,Test}.java
java -ea -cp "$w" Test
