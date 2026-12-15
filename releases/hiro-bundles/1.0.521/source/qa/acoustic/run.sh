#!/bin/bash
set -euo pipefail
base="$(cd "$(dirname "$0")" && pwd)"
old=$(realpath "$1")
new=$(realpath "$base/../../src")
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cd "$work"
export OPENBLAS_NUM_THREADS=1 OMP_NUM_THREADS=1
mkdir fixtures old new
python3 "$base/compare.py" generate
for label in old new; do
  if [ "$label" = old ];then src="$old"; main=Previous; extra=(); else src="$new";main=Simulate;extra=("$src/VoicePipeline.java");fi
  javac -proc:none -encoding UTF-8 -d "$label" "$src"/{VoiceStudio,VoicePcm,StudioFlags,MicNoiseFilter,Rn*}.java "${extra[@]}" "$base/$main.java"
  java -XX:ActiveProcessorCount=2 -Xmx128m -cp "$label" "app.zipper.knot.$main" "$label" 4 fixtures/*.pcm
done
python3 "$base/compare.py" measure
cp results.json summary.json "$base/"
