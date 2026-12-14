#!/usr/bin/env bash
# JDK 21, Python 3 and Mesa libEGL.so.1/libGLESv2.so.2 on Linux.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
source_dir="$here/../../quality"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
python3 - "$source_dir/QualityGl.java" "$tmp/Vertex.java" <<'PY'
import pathlib,sys,re
s=pathlib.Path(sys.argv[1]).read_text()
vertex=re.search(r'private static final String VERTEX\s*=\s*((?:"(?:[^"\\]|\\.)*"\s*\+?\s*)+);',s)[1]
pathlib.Path(sys.argv[2]).write_text("package app.hiro.mxplay; class Vertex { static final String CODE="+vertex+"; }")
PY
javac --enable-preview --release 21 -d "$tmp" "$here"/{GLES30,MotionFbo}.java "$tmp"/Vertex.java \
    "$source_dir"/{QualityShader,QualityMotion,QualityMotionShader}.java
export EGL_PLATFORM=surfaceless LIBGL_ALWAYS_SOFTWARE=1 LP_NUM_THREADS=3
run_scene() {
    java --enable-preview --enable-native-access=ALL-UNNAMED -Xmx256m -cp "$tmp" \
        "-Dwidth=$1" "-Dheight=$2" "-Dhlg=${3:-false}" app.hiro.mxplay.MotionFbo
}
run_scene 321 181
run_scene 181 321
run_scene 321 181 true
run_scene 181 321 true
if [[ ${FULL_UHD:-0} == 1 ]]; then
    run_scene 3840 2160
    run_scene 2160 3840
    run_scene 3840 2160 true
    run_scene 2160 3840 true
fi
