"""Verify that the new patch's instruction changes are independent of the two prior patches."""
from pathlib import Path
import sys
out = Path(sys.argv[1])

def records(path):
    return dict(row.split('\t', 1) for row in path.read_text().splitlines())

base = records(out / 'baseline.tsv')
expanded = records(out / 'single/methods.tsv')
both_channels = records(out / 'full-splits/methods.tsv')
assert expanded == both_channels, 'Standalone and aggregate produce different method bodies'
assert set(base) <= set(expanded), 'The new patch removed a class or method'
changes = {name: val for name, val in expanded.items() if base.get(name) != val}
assert changes, 'The patch made no changes'
for case in ('widget', 'home', 'both'):
    control = records(out / case / 'control.tsv')
    combo = records(out / (case + '-new') / 'methods.tsv')
    modified_in_both = [name for name in changes if base.get(name) != control.get(name)]
    assert not modified_in_both, (case, modified_in_both)
    expected = control | changes
    diffs = [name for name in expected.keys() | combo.keys() if expected.get(name) != combo.get(name)]
    assert not diffs, (case, diffs)
    print(case, 'with the new patch matches both independently applied changes across', len(combo), 'records')
print('The new patch changed the following class/method records:')
for name in sorted(changes):
    print(name)
