#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
cli="${MORPHE_CLI:?Set MORPHE_CLI to a local Morphe CLI jar}"
out="${OUT:-out}"
input="${INPUT:?Set INPUT to the original application}"
target="${1:?MPP required}"
label="${2:-base}"
name="現在の天気ウィジェットの文字崩れを補正"
mkdir -p "$out/apply-$label"
java -Xmx300m -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -XX:MaxDirectMemorySize=64m -jar "$cli" patch -p "$target" --exclusive -e "$name" --validate -t "$out/apply-$label/tmp" -r "$out/apply-$label/result.json" -o "$out/apply-$label/patched.apk" "$input" > "$out/apply-$label/apply.log" 2>&1
python3 - "$out/apply-$label" "$name" <<'PY'
import json,sys,zipfile
from pathlib import Path
folder = Path(sys.argv[1])
data = json.loads((folder / 'result.json').read_text())
print(data)
assert data['success'] and not data['failedPatches']
assert data['appliedPatches'] == [sys.argv[2]]
assert data['packageName'] == 'jp.co.yahoo.android.weather.type1' and data['packageVersion'] == '11.39.0'
assert {s['step'] for s in data['stepResults'] if s['success']} >= {'PATCHING','REBUILDING','SIGNING'}
with zipfile.ZipFile(folder / 'patched.apk') as z:
    assert z.testzip() is None
PY
if [[ -n "${APKSIGNER:-}" ]]; then
    "$APKSIGNER" verify --verbose --min-sdk-version 32 "$out/apply-$label/patched.apk" > "$out/apply-$label/signature.txt"
    grep -q 'Verified using v[23] scheme .*: true' "$out/apply-$label/signature.txt"
fi
