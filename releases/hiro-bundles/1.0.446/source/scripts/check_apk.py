"""Require every APK entry except the dex that embeds the changed renderer to be identical."""
from pathlib import Path
import re
from sys import argv
from zipfile import ZipFile

for i in [1, 3]:
    before, after = map(Path, argv[i:i+2])
    with ZipFile(before) as a, ZipFile(after) as b:
        entries = set(a.namelist())
        assert entries == set(b.namelist()) and len(entries) == len(a.namelist()) == len(b.namelist())
        changes = {name for name in entries if a.read(name) != b.read(name)}
        assert len(changes) == 1, changes
        changed = changes.pop()
        assert re.fullmatch(r'classes[0-9]*\.dex', changed), changed
        assert b'Lapp/hiro/yahooweather/card/WeatherCard$Face;' in b.read(changed)
        print(f'{after.parent.name}: {len(entries)-1:,} APK entries byte-identical, including manifest and resources; {changed} contains the renderer.')
