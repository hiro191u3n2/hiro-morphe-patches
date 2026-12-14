#!/usr/bin/env bash
set -euo pipefail
base="$(cd "$(dirname "$0")" && pwd)"
old=$(realpath "${1:-$base/../knot/src}")
new=$(realpath "${2:-$base/../release/source/src}")
cd "$base"
export PATH="$base/../tools/bin:$PATH" OPENBLAS_NUM_THREADS=1 OMP_NUM_THREADS=1
mkdir -p fixtures old new
python3 compare.py generate
buildrun(){
  local label="$1" src="$2" max="$3"
  javac -proc:none -encoding UTF-8 -d "$label" "$src"/{VoiceStudio,VoicePcm,StudioFlags,MicNoiseFilter,Rn*}.java Simulate.java
  java -XX:ActiveProcessorCount=2 -Xmx128m -cp "$label" app.zipper.knot.Simulate "$label" "$max" fixtures/*.pcm
}
buildrun old "$old" 3 & pid=$!
buildrun new "$new" 4
wait "$pid"
python3 compare.py measure
