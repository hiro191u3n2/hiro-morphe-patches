#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
src="${1:-../runtime/Instagram458Back.java}"
tools="${2:-../../tools}"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
sha256sum "$src"
"$tools/javac" -proc:none --release 8 -cp "$tools/android.jar" -d "$out" "$src"
"$tools/javac" -proc:none --release 8 -cp "$out" -d "$out" $(find . -name '*.java')
# Only fixture class names are changed. Production code and its reflection keys are untouched.
python3 - "$out" <<'PY'
from pathlib import Path
import sys
root=Path(sys.argv[1])
for p in list(root.rglob('*.class')):
 if p.relative_to(root).parts[0]=='app':continue
 new=p.with_name('0'+p.name[1:]) if p.parent.name=='X' and p.name.startswith('Q') else p
 new.write_bytes(p.read_bytes().replace(b'X/Q',b'X/0'))
 if new!=p:p.unlink()
PY
java -Xmx96m -cp "$out" Back458HostTest
