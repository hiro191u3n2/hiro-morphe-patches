#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${MORPHE_CLI:?Set MORPHE_CLI to the Morphe desktop CLI jar}"
if (( $# != 3 )); then
    echo 'Usage: qa/apply.sh patch.mpp original.apk new_result_directory' >&2
    exit 2
fi
patch=$(realpath "$1")
input=$(realpath "$2")
result=$(realpath -m "$3")
mkdir "$result"
name='Android 17のコード受信・コピーを修正'
cmd=(java -Xmx340m -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -jar "$MORPHE_CLI")
"${cmd[@]}" list-patches --patches "$patch" -f io.github.jd1378.otphelper -p -v --out="$result/catalog.txt"
"${cmd[@]}" patch -p "$patch" --exclusive -e "$name" --validate --save-original=OFF -t "$result/scratch" -r "$result/report.json" -o "$result/copysms.apk" "$input" >"$result/apply.log" 2>&1
python3 - "$result" "$input" "$name" <<'PY'
import json, sys
from pathlib import Path
from zipfile import ZipFile
result, original, name = sys.argv[1:]
result = Path(result)
status = json.loads((result / 'report.json').read_bytes())
assert status['success'] and not status['failedPatches'] and status['appliedPatches'] == [name], status
assert (status['packageName'], status['packageVersion']) == ('io.github.jd1378.otphelper', '1.20.7'), status
assert {'PATCHING', 'REBUILDING', 'SIGNING'} <= {s['step'] for s in status['stepResults'] if s['success']}, status
catalog = (result/'catalog.txt').read_text()
assert name in catalog and '1.20.7' in catalog, catalog
with ZipFile(original) as stock, ZipFile(result / 'copysms.apk') as patched:
    assert patched.testzip() is None
    assert patched.read('AndroidManifest.xml') == stock.read('AndroidManifest.xml')
    for entry in stock.namelist():
        if entry.startswith(('res/', 'lib/')) or entry == 'resources.arsc':
            assert stock.read(entry) == patched.read(entry), entry
PY
java -cp "$MORPHE_CLI" qa/VerifySignature.java "$result/copysms.apk" | tee "$result/signature.txt"
java -cp "$MORPHE_CLI" qa/CheckHooks.java "$result/copysms.apk" > "$result/extension-calls.txt"
for side in original patched; do
    apk="$input"
    if [[ "$side" == patched ]]; then apk="$result/copysms.apk"; fi
    java -cp "$MORPHE_CLI" qa/CheckMethods.java "$apk" "$result/$side.tsv"
done
python3 - "$result" <<'PY'
from pathlib import Path
import sys
root = Path(sys.argv[1])
def methods(side):
    return dict(line.split('\t') for line in (root/f'{side}.tsv').read_text().splitlines())
before,after = methods('original'),methods('patched')
assert before.keys() <= after.keys(), before.keys() - after.keys()
changed = sorted(k for k in before if before[k] != after[k])
added = sorted(after.keys() - before.keys())
(root/'changed-methods.txt').write_text('\n'.join(changed) + '\n')
new_callbacks = [k for k in added if '->' in k and k.split('->', 1)[0] in before]
(root/'stock-methods.txt').write_text('\n'.join(sorted(changed + new_callbacks)) + '\n')
(root/'added-methods.txt').write_text('\n'.join(added) + '\n')
print(f'{len(changed)} existing declarations changed; {len(added)} new declarations.')
PY
: "${ANDROID_ALL:?Set ANDROID_ALL to the Android 17 Robolectric framework implementation jar}"
java -Xmx280m -cp "$MORPHE_CLI" qa/CheckRegisterTypes.java "$result/copysms.apk" "$result/stock-methods.txt" "$ANDROID_ALL" | tee "$result/registers.txt"
java -cp "$MORPHE_CLI" qa/CheckSdkBranch.java "$result/copysms.apk" | tee "$result/sdk-branch.txt"
java -cp "$MORPHE_CLI" qa/CheckStockLinks.java "$result/copysms.apk" > "$result/stock-links.txt"
java -cp "$MORPHE_CLI" qa/CheckLaunchRouting.java "$result/copysms.apk" | tee "$result/intent-routing.txt"
