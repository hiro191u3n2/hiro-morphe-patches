"""The new DEX provider logic is confined to the forecast hook and its D8-generated classes."""
from pathlib import Path
from sys import argv

def read(file):
    return dict(line.split('\t') for line in Path(file).read_text().splitlines())

before, after = map(read, argv[1:])
prefix = 'Lapp/hiro/yahooweathercard/patches/SunsetCaptureHook'
def affected(key):
    owner = key.split('->', 1)[0]
    return owner == prefix + ';' or owner.startswith(prefix + '$$ExternalSynthetic')
changed = {key for key in before.keys() | after.keys() if before.get(key) != after.get(key)}
assert changed and all(affected(key) for key in changed), sorted(key for key in changed if not affected(key))
print(f"{len(changed)} changed provider records within SunsetCaptureHook and its compiler-generated classes. "
      f"All {len(before.keys() & after.keys() - changed):,} other provider records match.")
