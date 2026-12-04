"""Compare method tables of the 445 and 446 patched applications in both selection modes."""
from pathlib import Path
from sys import argv


def read(path):
    return dict(line.split('\t') for line in Path(path).read_text().splitlines())


def compare(before, after):
    a, b = read(before), read(after)
    assert a.keys() == b.keys(), (a.keys() - b.keys(), b.keys() - a.keys())
    changes = {name for name in a if a[name] != b[name]}
    assert len(changes) == 1, sorted(changes)
    changed = next(iter(changes))
    assert changed.startswith('Lapp/hiro/yahooweather/card/WeatherCard$Face;->header('), changed
    print(f'{len(a)-1:,} existing records match; only {changed} differs.')
    return changed, a[changed], b[changed]


assert compare(argv[1], argv[2]) == compare(argv[3], argv[4])
