from datetime import datetime, timezone
from hashlib import file_digest
from os import environ, utime
from pathlib import Path
from tempfile import TemporaryDirectory
import shutil
import subprocess
from zipfile import ZipFile

out = Path(environ['OUT']).resolve()
version = environ['VERSION']
stamp = environ.get('BUILD_TIMESTAMP') or datetime.now(timezone.utc).strftime('%Y-%m-%dT%H:%M:%S')
(out/'stamp').write_text(stamp)
manifest, extension = 'META-INF/MANIFEST.MF', 'extensions/yahoo_live_weather_card.mpe'
previous = (out/'previous.dex').read_bytes()
updated = (out/'updated.dex').read_bytes()
assert previous != updated

def change_manifest(raw, old, new):
    lines = raw.decode().splitlines()
    assert lines.count('Version: ' + old) == 1 and sum(i.startswith('Timestamp: ') for i in lines) == 1
    lines = [('Version: ' + new if i == 'Version: ' + old else
              'Timestamp: ' + stamp if i.startswith('Timestamp: ') else i) for i in lines]
    return ('\r\n'.join(lines) + '\r\n').encode()

def digest(file):
    with file.open('rb') as handle:
        return file_digest(handle, 'sha256').hexdigest()

def build(base, target, old_version, new_version):
    with ZipFile(base) as original, TemporaryDirectory(dir=out) as tmp:
        assert original.read(extension) == previous, 'Two source bundles carry different Yahoo runtime'
        fields = {manifest: change_manifest(original.read(manifest), old_version, new_version), extension: updated}
        for name, data in fields.items():
            f = Path(tmp)/name
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_bytes(data)
            entry_epoch = datetime.fromisoformat(stamp).replace(tzinfo=timezone.utc).timestamp()
            utime(f, (entry_epoch, entry_epoch))
        # Info-ZIP copies unchanged entries as compressed data, avoiding re-compression or catalog changes.
        shutil.copyfile(base, target)
        subprocess.run(['zip', '-q', '-X', str(target), manifest, extension], cwd=tmp, env={**environ, "TZ": "UTC"}, check=True)
        with ZipFile(target) as new:
            assert new.namelist() == original.namelist() and len(set(new.namelist())) == len(new.namelist())
            assert new.testzip() is None
            changed = {key for key in original.namelist() if original.read(key) != new.read(key)}
            assert changed == set(fields), changed
            assert all(new.read(key) == value for key,value in fields.items())
            print(f'{len(new.namelist())-2} existing entries match, updated manifest and runtime only.')
        print(target, target.stat().st_size, digest(target))

build(Path(environ['BASE_MPP']),out/f'Hiro_Morphe_Patches_v{version}.mpp',environ.get('PREVIOUS_VERSION','1.0.446'),version)
build(Path(environ['BASE_STANDALONE']),out/'Yahoo_Weather_Live_Card_11.39.0_v1.0.3.mpp','1.0.2','1.0.3')
