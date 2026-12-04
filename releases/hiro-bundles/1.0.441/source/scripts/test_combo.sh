#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${MORPHE_CLI:?Set MORPHE_CLI to a local Morphe CLI jar}"
: "${INPUT:?Set INPUT to the original APK}"
: "${MPP:?Set MPP to the aggregate candidate MPP}"
out="${OUT:-out}/both"
mkdir -p "$out"
name=天気ホームの不要な欄を非表示
widget=現在の天気ウィジェットの文字崩れを補正
java -Xmx300m -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -XX:MaxDirectMemorySize=64m -jar "$MORPHE_CLI" patch -p "$MPP" --exclusive -e "$name" -e "$widget" --validate -t "$out/tmp" -r "$out/result.json" -o "$out/patched.apk" "$INPUT" > "$out/apply.log" 2>&1
python3 - "$out/result.json" "$name" "$widget" <<'PY'
import json,sys
from pathlib import Path
d=json.loads(Path(sys.argv[1]).read_text())
assert d['success'] and not d['failedPatches']
assert sorted(d['appliedPatches'])==sorted(sys.argv[2:])
assert {s['step'] for s in d['stepResults'] if s['success']} >= {'PATCHING','REBUILDING','SIGNING'}
PY
