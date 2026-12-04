"""Check the separately selectable home-page and widget fixes using actual APK method records."""

import sys
from pathlib import Path

def records(path):
    return dict(row.split('\t', 1) for row in Path(path).read_text().splitlines())

baseline, widget, home, both = (records(arg) for arg in sys.argv[1:])
for title, patched in [('widget', widget), ('home', home), ('both', both)]:
    missing = set(baseline) - set(patched)
    assert not missing, (title, sorted(missing))
widget_changes = {key for key in widget if widget[key] != baseline.get(key)}
home_changes = {key for key in home if home[key] != baseline.get(key)}
assert widget_changes and home_changes
assert not (home_changes & widget_changes)
expected = baseline | {key: widget[key] for key in widget_changes} | {key: home[key] for key in home_changes}
different = {key for key in (expected.keys() | both.keys()) if expected.get(key) != both.get(key)}
assert not different, sorted(different)
print(f"Home changed {len(home_changes)} method/class records, with no shared records across the two patches.")
for key in sorted(home_changes):
    print(key)
print(f"Both patches have exactly the changes of applying each individually across all {len(both)} records.")
