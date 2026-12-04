"""Compare original-APK applications with the three previous independent patch results and their union."""
import sys
from pathlib import Path
from zipfile import ZipFile
from check_profiles import validate


def read(file):
    return dict(record.split('\t') for record in Path(file).read_text().splitlines())


def check_apk(before, after):
    with ZipFile(before) as a, ZipFile(after) as b:
        resources = lambda z: {entry for entry in z.namelist() if not (entry.startswith('classes') and entry.endswith('.dex'))}
        keys = resources(a)
        generated = {'assets/art-profile/baseline.prof','assets/dexopt/baseline.prof','assets/dexopt/baseline.profm'}
        assert keys == resources(b) and all(a.read(name) == b.read(name) for name in keys-generated), 'Resources changed'
        assert validate(a) == validate(b)
        return len(keys-generated)


def group(method):
    owner = method.split('->',1)[0]
    if owner in {'LHiroLiveWeatherCard;', 'LHiroSunset;', 'LHiroLiveObservations;', 'LHiroLiveGlanceClock;'} or owner.startswith('LHiroLiveGlanceClock$'):
        return 'card'
    if method == 'Loy;->invoke(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;':
        return 'card'
    if method in {'Ljp/co/yahoo/android/weather/feature/widget/manage/WidgetUpdateWorker;->e(Lcu1;)Ljava/lang/Object;',
                  'Lr99;->m(Lcu1;)Ljava/lang/Object;', 'Lkv9;->a(Lcu1;)Ljava/lang/Object;'}:
        return 'schedule'
    if method in {'LHiroSharedWidgetLocation;->needed(Landroid/content/Context;)Z',
                  'LHiroSharedWidgetLocation;->others(Landroid/content/Context;)Z'}:
        return 'schedule'
    if owner in {'LHiroLiveSchedule;', 'LHiroLiveArea;'} or owner.startswith(('LHiroLiveSchedule$', 'LHiroLiveArea$')):
        return 'schedule'
    if owner == 'Lapp/hiro/yahooweather/runtime/LiveWidgetSizes;':
        return 'sizes'
    return None

out=Path(sys.argv[1])
seen={}
for name,kind,old in zip(['single','schedule','sizes','splits'],['card','schedule','sizes','all'],sys.argv[2:]):
    old=Path(old)
    a,b = read(old),read(out/('applied-'+name)/'methods.tsv')
    altered={key:(a.get(key),b.get(key)) for key in sorted(a.keys()|b.keys()) if a.get(key) != b.get(key)}
    bad=[key for key in altered if group(key) not in ({kind} if kind!='all' else {'card','schedule','sizes'})]
    target=out/('delta-'+name+'.tsv')
    target.write_text(''.join(f'{key}\t{changes[0]}\t{changes[1]}\n' for key,changes in altered.items()))
    assert not bad, bad
    assert altered, kind
    if kind == 'all':
        assert altered == seen, sorted(altered.keys() ^ seen.keys())
    else:
        assert not (seen.keys() & altered.keys())
        seen.update(altered)
    same = check_apk(old.parent/'patched.apk',out/('applied-'+name)/'patched.apk')
    print(f'{kind}: {len(altered)} changed/added/deleted records; {len(a.keys() & b.keys() - altered.keys()):,} unchanged records; all {same:,} non-DEX, non-ART-profile entries unchanged')
