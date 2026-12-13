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
EGL_PLATFORM=surfaceless LIBGL_ALWAYS_SOFTWARE=1 LP_NUM_THREADS=3 \
    java --enable-preview --enable-native-access=ALL-UNNAMED -Xmx256m -cp "$tmp" app.hiro.mxplay.MotionFbo
