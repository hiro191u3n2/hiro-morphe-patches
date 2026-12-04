from copy import copy
from datetime import datetime, timezone
import hashlib
import os
import shutil
from functools import partial
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

out = Path(os.environ['OUT'])
src = Path(os.environ['SRC'])
version = os.environ['VERSION']
name = os.environ['NAME']
base_mpp = Path(os.environ['BASE_MPP'])
manifest = 'META-INF/MANIFEST.MF'
catalog = 'META-INF/hiro-publication/manager-catalog.tsv'
row = f'jp.co.yahoo.android.weather.type1\tYahoo!天気\t{name}'
stamp = os.getenv('BUILD_TIMESTAMP') or datetime.now(timezone.utc).strftime('%Y-%m-%dT%H:%M:%S')
(out / 'stamp').write_text(stamp)
def patched_manifest(raw, *, standalone):
    updated = dict(Version='1.0.0' if standalone else version, Timestamp=stamp,
                   Description='Layout correction for the Yahoo Weather Japan current conditions widget.')
    if standalone:
        updated['Name'] = 'Hiro Yahoo Weather Widget'
        updated['Source'] = 'local'
    lines = raw.decode().splitlines()
    for key in updated:
        assert sum(line.startswith(key + ': ') for line in lines) == 1, key
    return ('\r\n'.join(k + ': ' + updated[k] if (k := line.partition(': ')[0]) in updated else line for line in lines) + '\r\n').encode()

additions = {}
for p in sorted((out / 'provider').rglob('*.class')):
    additions[p.relative_to(out / 'provider').as_posix()] = p.read_bytes()
if not additions:
    raise ValueError('No host-side provider class')
if (out / 'rdex/classes.dex').exists():
    additions['extensions/yahoo_weather.mpe'] = (out / 'rdex/classes.dex').read_bytes()
for p in sorted((src / 'extra').rglob('*')):
    if p.is_file():
        additions[p.relative_to(src / 'extra').as_posix()] = p.read_bytes()

def digest(path):
    with path.open('rb') as handle:
        checksum = hashlib.sha256()
        for chunk in iter(partial(handle.read, 128 * 1024), b''):
            checksum.update(chunk)
        return checksum.hexdigest()

def equal_entries(first, second, name):
    with first.open(name) as old, second.open(name) as new:
        while True:
            data = old.read(128 * 1024)
            if data != new.read(128 * 1024):
                return False
            if not data:
                return True

def check_archive(target, expected):
    with ZipFile(target) as z:
        assert len(set(z.namelist())) == len(z.namelist())
        assert z.testzip() is None
        assert len(z.namelist()) == expected
        assert z.read(catalog).decode().splitlines().count(row) == 1
    print(target, target.stat().st_size, digest(target))

with ZipFile(base_mpp) as base:
    assert not (set(additions) & set(base.namelist()))
    rows = base.read(catalog).decode().splitlines()
    assert row not in rows
    contents = dict(additions)
    contents.update({
        manifest: patched_manifest(base.read(manifest), standalone=False),
        catalog: ('\n'.join(sorted([*rows, row])) + '\n').encode(),
        'classes.dex': (out / 'merged.dex').read_bytes(),
    })
    aggregate = out / f'Hiro_Morphe_Patches_v{version}.mpp'
    with ZipFile(aggregate, 'w') as z:
        for entry in base.infolist():
            if entry.filename in contents:
                z.writestr(copy(entry), contents.pop(entry.filename))
            else:
                with base.open(entry) as source, z.open(copy(entry), 'w') as destination:
                    shutil.copyfileobj(source, destination, 128 * 1024)
        for path, data in contents.items():
            z.writestr(path, data, compress_type=ZIP_DEFLATED)
    check_archive(aggregate, len(base.infolist()) + len(additions))
    with ZipFile(aggregate) as z:
        for old in base.infolist():
            if old.filename not in {manifest, catalog, 'classes.dex'}:
                assert equal_entries(z, base, old.filename), old.filename
    standalone = out / 'Yahoo_Weather_Widget_11.39.0_v1.0.0.mpp'
    with ZipFile(standalone, 'w', compression=ZIP_DEFLATED) as z:
        z.writestr(manifest, patched_manifest(base.read(manifest), standalone=True))
        z.writestr(catalog, (row + '\n').encode())
        z.writestr('classes.dex', (out / 'pdex/classes.dex').read_bytes())
        for path, data in additions.items():
            z.writestr(path, data)
    check_archive(standalone, len(additions) + 3)
