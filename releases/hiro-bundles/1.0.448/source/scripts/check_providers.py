"""Compare every host-side patch class outside the three Yahoo widget selections."""
from pathlib import Path
from sys import argv

def read(file):
    selected = ('Lapp/hiro/yahooweather/patches/', 'Lapp/hiro/yahooweathercard/patches/', 'Lapp/hiro/yahoorefresh/patches/')
    return dict(line.split('\t') for line in Path(file).read_text().splitlines() if not line.startswith(selected))

before, after = map(read, argv[1:])
assert before == after, [k for k in before.keys() | after.keys() if before.get(k) != after.get(k)][:25]
print(f"All {len(before):,} unrelated provider class and method records match.")
