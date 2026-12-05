"""Apply the named independent Yahoo Japan Weather selections and verify the signed result."""
import json
import os
import subprocess
import sys
from pathlib import Path
from zipfile import ZipFile

jar, bundle, input_apk, path, *choices = sys.argv[1:]
work = Path(path)
work.mkdir(parents=True, exist_ok=True)
result = work / 'result.json'
output_apk = work / 'patched.apk'
with (work / 'apply.log').open('wb') as log:
    cmd = ['java', '-Xmx300m', '-XX:+UseSerialGC', '-XX:ActiveProcessorCount=2', '-XX:MaxDirectMemorySize=64m',
           '-jar', jar, 'patch', '-p', bundle, '--exclusive']
    for patch in choices:
        cmd.extend(['-e', patch])
    cmd.extend(['--validate', '-t', str(work / 'tmp'), '-r', str(result), '-o', str(output_apk), input_apk])
    subprocess.run(cmd, stdout=log, stderr=subprocess.STDOUT, check=True)
status = json.loads(result.read_text())
assert status['success'] and not status['failedPatches'], status
assert sorted(status['appliedPatches']) == sorted(choices), status
assert status['packageName'] == 'jp.co.yahoo.android.weather.type1' and status['packageVersion'] == '11.39.0'
assert {s['step'] for s in status['stepResults'] if s['success']} >= {'PATCHING','REBUILDING','SIGNING'}
with ZipFile(output_apk) as z:
    assert z.testzip() is None
java = ['java', '-Xmx220m', '-XX:+UseSerialGC', '-XX:ActiveProcessorCount=2', '-cp', jar + os.pathsep + 'scripts']
with (work / 'signature.txt').open('wb') as f:
    subprocess.run(java + ['VerifyApkSignature', str(output_apk)], stdout=f, stderr=subprocess.STDOUT, check=True)
with (work / 'methods.log').open('wb') as f:
    subprocess.run(java + ['CheckMethods', str(output_apk), str(work / 'methods.tsv')], stdout=f, stderr=subprocess.STDOUT, check=True)
print(f"{work.name} signed and verified with {len(choices)} patch(es)", flush=True)
