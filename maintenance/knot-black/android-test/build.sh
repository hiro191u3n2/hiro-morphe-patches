#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
base="${1:-../k615}"
dex="${RUNTIME_DEX:-$base/runtimeDex/classes.dex}"
android="${ANDROID_JAR:-$base/android.jar}"
d8="${D8_JAR:-$base/d8.jar}"
dump="${DEXDUMP:-$base/dexdump}"
export JAVA_TOOL_OPTIONS="-XX:-UsePerfData -XX:ActiveProcessorCount=1 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xmx192m"
mkdir -p build
rm -rf build/classes build/dex
rm -f build/probe.jar build/android.log
mkdir -p build/classes build/dex
mapfile -t sources < <(find src -name '*.java' | LC_ALL=C sort)
javac -g:none -encoding UTF-8 -proc:none -source 11 -target 11 -classpath "$android" -d build/classes "${sources[@]}"
mapfile -t classes < <(find build/classes -name '*.class' | LC_ALL=C sort)
java -cp "$d8" com.android.tools.r8.D8 --release --min-api 26 --lib "$android" --output build/dex "${classes[@]}"
"$dump" -c build/dex/classes.dex
if [[ ${COMPILE_ONLY:-0} == 1 ]]; then
  echo 'Compiled Android framework test probe only.'
  exit 0
fi
test -s "$dex"
"$dump" -c "$dex"
python3 - "$dex" <<'PY'
from hashlib import sha256
from pathlib import Path
import sys
from zipfile import ZipFile, ZIP_STORED
runtime=Path(sys.argv[1]).read_bytes()
probe=Path('build/dex/classes.dex').read_bytes()
assert b'Lapp/zipper/knot/hooks/PureBlack;' in runtime
assert b'Lapp/zipper/knot/hooks/PureBlack;' not in probe
for name in (b'correct',b'correctDirectory'):
    assert name+b'\0' in runtime, 'missing runtime method '+repr(name)
with ZipFile('build/probe.jar','w',compression=ZIP_STORED) as z:
    z.writestr('classes.dex',probe)
    z.writestr('classes2.dex',runtime)
with ZipFile('build/probe.jar') as z:
    assert z.testzip() is None and z.read('classes2.dex')==runtime
print('Runtime DEX SHA-256',sha256(runtime).hexdigest())
PY
