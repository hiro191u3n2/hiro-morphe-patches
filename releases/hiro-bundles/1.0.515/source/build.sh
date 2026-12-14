#!/usr/bin/env bash
set -euo pipefail
base=$(realpath "$1")
tools=$(realpath "$2")
out=$(realpath -m "$3")
stamp=$4
cd "$(dirname "$0")"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work"/{helpers,code,overlay,app}
unzip -p "$base" classes.dex > "$work/base.dex"
cp="$tools/provider.jar"
javac -encoding UTF-8 --release 8 -proc:none -cp "$tools/android.jar" -d "$work/app" stubs/com/mxtech/{media,videoplayer}/*.java runtime/*.java top/TopBar.java
for name in DisplayRate OpenVideo Seek PerfInfo Overlay TopBar QualityFit QualityRgb; do
    mkdir "$work/$name"
    java -XX:ActiveProcessorCount=3 -Xmx400m -cp "$tools/r8.jar" com.android.tools.r8.D8 --release --min-api 21 --lib "$tools/android.jar" --classpath "$work/app" --output "$work/$name" "$work/app/app/hiro/mxplay/$name.class" $(find "$work/app/app/hiro/mxplay" -name "$name"'$*.class' | sort)
done
mkdir "$work/sdr" "$work/Quality"
javac -encoding UTF-8 --release 8 -proc:none -cp "$tools/android.jar" -d "$work/sdr" quality/stubs/*.java stubs/com/mxtech/media/{a,b}.java quality/*.java
java -XX:ActiveProcessorCount=3 -Xmx450m -cp "$tools/r8.jar" com.android.tools.r8.D8 --release --min-api 21 --lib "$tools/android.jar" --classpath "$work/sdr" --output "$work/Quality" "$work/sdr/app/hiro/mxplay/"*.class
python3 - "$work" <<'PY'
import base64,sys,pathlib
w=pathlib.Path(sys.argv[1])
s="package app.hiro.mxplay.patches;\npublic final class Payload {\n"
for const,name in [('FRAMES','DisplayRate'),('OPEN','OpenVideo'),('SEEK','Seek'),('PERF','PerfInfo'),('OVERLAY','Overlay'),('TOP','TopBar'),('PICTURE','Quality'),('FIT','QualityFit'),('RGB','QualityRgb')]:
    b=base64.b64encode((w/name/'classes.dex').read_bytes()).decode('ascii')
    literal='"'+b+'"'
    if len(b)>60000: literal='new StringBuilder()'+''.join('.append("'+b[i:i+30000]+'")' for i in range(0,len(b),30000))+'.toString()'
    s+='public static final String '+const+'='+literal+';\n'
    print(name,'bytes',len(b)*3//4)
(w/'Payload.java').write_text(s+'}\n')
PY
javac -encoding UTF-8 -proc:none --release 11 -cp "$cp" -d "$work/overlay" MxPlaybackPatch.java *Hooks.java top/MxListInsetsPatch.java "$work/Payload.java"
java -XX:ActiveProcessorCount=3 -Xmx600m -cp "$tools/r8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$JAVA_HOME" --lib "$tools/android.jar" --classpath "$cp" --output "$work/code" "$work/overlay/app/hiro/"*/patches/*.class
javac -encoding UTF-8 -proc:none -cp "$cp" -d "$work/helpers" MergeQueue.java BundleCatalog.java
java -Xmx750m -cp "$work/helpers:$cp" MergeQueue "$work/base.dex" "$work/code/classes.dex" "$work/overlay/classes.dex"
python3 pack.py "$base" "$work/overlay" "$out" "$stamp"
java -cp "$work/helpers:$cp" BundleCatalog "$out" > "$work/actual.tsv"
cmp "$work/actual.tsv" <(unzip -p "$out" META-INF/hiro-publication/manager-catalog.tsv)
