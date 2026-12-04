"""Compare original method fingerprints for standalone and existing-patches-plus-card builds."""
from pathlib import Path
import sys

stock_path, prior_path, standalone_path, bundle_path = map(Path, sys.argv[1:])
def records(path):
    return dict(line.split('\t', 1) for line in path.read_text().splitlines())

stock = records(stock_path)
prior = records(prior_path)
standalone = records(standalone_path)
bundle = records(bundle_path)
changed = {key for key in stock if stock[key] != standalone.get(key)}
assert changed == {'Lwi1;->e(Lja7;Lu66;Lsya;Le34;I)V'}, sorted(changed)
extra = {key: value for key, value in standalone.items() if key not in stock}
assert extra and all(key.startswith(('LHiroLiveWeatherCard;', 'Lapp/hiro/yahooweather/card/')) for key in extra)
assert all(prior.get(key) == stock.get(key) for key in changed | extra.keys())
expected = dict(prior, **extra)
expected.update({key: standalone[key] for key in changed})
assert expected == bundle, [key for key in bundle.keys() | expected.keys() if bundle.get(key) != expected.get(key)]
print(f'{len(stock)} stock records, only the widget compositor changed; {len(extra)} new extension records.')
print(f'{len(bundle)} four-patch records match the independently applied card and previous three Yahoo selections.')
