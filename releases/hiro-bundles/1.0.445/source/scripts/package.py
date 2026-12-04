from copy import copy
from datetime import datetime, timezone
import hashlib
import os
from pathlib import Path
import shutil
from zipfile import ZIP_DEFLATED, ZipFile

out = Path(os.environ['OUT'])
version = os.environ['VERSION']
stamp = os.getenv('BUILD_TIMESTAMP') or datetime.now(timezone.utc).strftime('%Y-%m-%dT%H:%M:%S')
(out / 'stamp').write_text(stamp)
manifest = 'META-INF/MANIFEST.MF'
catalog = 'META-INF/hiro-publication/manager-catalog.tsv'
prefix = 'app/hiro/yahooweathercard/patches/'
extension = 'extensions/yahoo_live_weather_card.mpe'
row = 'jp.co.yahoo.android.weather.type1\tYahoo!天気\t' + os.environ['NAME']

def make_manifest(raw, standalone=False):
    fields = {'Version': '1.0.1' if standalone else version, 'Timestamp': stamp,
              'Description': 'Large temperature and weather readings, including local sunset, for the Yahoo Weather Japan current widget.'}
    if standalone:
        fields.update(Name='Hiro Yahoo Live Weather Card', Source='local')
    lines = raw.decode().splitlines()
    assert all(sum(line.startswith(key + ': ') for line in lines) == 1 for key in fields)
    return ('\r\n'.join(key + ': ' + fields[key] if (key := line.partition(': ')[0]) in fields else line
                         for line in lines) + '\r\n').encode()

replacements = {path.relative_to(out / 'provider').as_posix(): path.read_bytes()
                for path in (out / 'provider').rglob('*.class')}
assert replacements and all(name.startswith(prefix) for name in replacements)
assert prefix + 'YahooLiveWeatherCardPatch.class' in replacements
replacements[extension] = (out / 'rdex/classes.dex').read_bytes()

def equal_entries(old, new, name):
    with old.open(name) as a, new.open(name) as b:
        while True:
            part = a.read(128 * 1024)
            if part != b.read(128 * 1024): return False
            if not part: return True

def validate(art):
    with ZipFile(art) as z:
        assert len(z.namelist()) == len(set(z.namelist())) and z.testzip() is None
        assert z.read(catalog).decode().splitlines().count(row) == 1
    print(art, art.stat().st_size, hashlib.file_digest(art.open('rb'), 'sha256').hexdigest())

with ZipFile(os.environ['BASE_MPP']) as old:
    assert f'Version: {os.environ["PREVIOUS_VERSION"]}\r\n'.encode() in old.read(manifest)
    assert extension in old.namelist() and old.read(catalog).decode().splitlines().count(row) == 1
    updated = dict(replacements)
    updated[manifest] = make_manifest(old.read(manifest))
    updated['classes.dex'] = (out / 'merged.dex').read_bytes()
    aggregate = out / f'Hiro_Morphe_Patches_v{version}.mpp'
    with ZipFile(aggregate, 'w') as z:
        for info in old.infolist():
            name = info.filename
            if name in updated:
                z.writestr(copy(info), updated.pop(name))
            elif not name.startswith(prefix) or not name.endswith('.class'):
                with old.open(info) as source, z.open(copy(info), 'w') as dest:
                    shutil.copyfileobj(source, dest, 128 * 1024)
        for name, data in updated.items(): z.writestr(name, data, compress_type=ZIP_DEFLATED)
    validate(aggregate)
    with ZipFile(aggregate) as z:
        unchanged = {n for n in old.namelist() if not (n.startswith(prefix) and n.endswith('.class'))
                     and n not in {manifest, 'classes.dex', extension}}
        assert set(z.namelist()) == unchanged | replacements.keys() | {manifest, 'classes.dex'}
        assert all(equal_entries(old, z, name) for name in unchanged)
        print('Unchanged bundle entries:', len(unchanged))
    single = out / 'Yahoo_Weather_Live_Card_11.39.0_v1.0.1.mpp'
    with ZipFile(single, 'w', compression=ZIP_DEFLATED) as z:
        z.writestr(manifest, make_manifest(old.read(manifest), standalone=True))
        z.writestr(catalog, (row + '\n').encode())
        z.writestr('classes.dex', (out / 'pdex/classes.dex').read_bytes())
        for k, v in replacements.items(): z.writestr(k, v)
    validate(single)
