"""Check class and field declarations, method annotations and exception handlers independently."""
from pathlib import Path
from sys import argv

def declarations(path):
    return dict(line.split("\t") for line in Path(path).read_text().splitlines())

before, after = map(declarations, argv[1:])
changed = sorted(k for k in before.keys() | after.keys() if before.get(k) != after.get(k))
allowed_owners = {
    "LHiroLiveWeatherCard;", "LHiroLiveGlanceClock;",
    "LHiroSunset;", "LHiroSunset$Resolution;", "LHiroLiveSchedule;", "LHiroLiveArea;",
    "LHiroLiveArea$Result;", "LHiroLiveOfflineDraw;", "Lapp/hiro/yahooweather/runtime/LiveWidgetSizes;",
}
allowed_methods = {"Lq66;->d(Lny;Lcu1;)Ljava/lang/Object;", "Lr99;->m(Lcu1;)Ljava/lang/Object;"}
for key in changed:
    assert key.split("->", 1)[0] in allowed_owners or key in allowed_methods, key
    print("Declaration or catch-table change:", key)
print(f"{len(before.keys() & after.keys() - set(changed)):,} matching declaration records, {len(changed)} changed.")
