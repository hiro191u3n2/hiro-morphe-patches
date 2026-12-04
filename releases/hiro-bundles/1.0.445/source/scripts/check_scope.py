from pathlib import Path
import sys
def read(path):
    return dict(line.split('\t',1) for line in Path(path).read_text().splitlines())
stock, previous, single, combined = map(read, sys.argv[1:])
render = 'Lwi1;->e(Lja7;Lu66;Lsya;Le34;I)V'
data = 'Lq66;->d(Lny;Lcu1;)Ljava/lang/Object;'
assert {k for k in stock if stock[k]!=single.get(k)} == {render, data}
assert {k for k in stock if previous[k]!=combined.get(k)} == {data}
def design(k):
    return k.startswith(('LHiroLiveWeatherCard','LHiroSunset','Lapp/hiro/yahooweather/card/'))
assert all(design(k) for k in single if k not in stock), [k for k in single if k not in stock and not design(k)]
assert {k:v for k,v in single.items() if design(k)} == {k:v for k,v in combined.items() if design(k)}
prev_unrelated = {k:v for k,v in previous.items() if not design(k) and k!=data}
assert prev_unrelated == {k:v for k,v in combined.items() if not design(k) and k!=data}
print(f'All {len(stock)} stock records retained. Only visual entry and forecast capture changed standalone; visual entry identical to v444 when applying all patches.')
print(f'All {len(prev_unrelated)} unrelated combined records including the screen-aware scheduler match v444 exactly; {len(combined)} current records.')
