from pathlib import Path
import sys
def read(path):
    return dict(row.split('\t',1) for row in Path(path).read_text().splitlines())
base, prior, single, all_patches = map(read,sys.argv[1:])
changed = {
    'Ljp/co/yahoo/android/weather/app/ReleaseApplication;->onCreate()V',
    'Ls12;->onReceive(Landroid/content/Context;Landroid/content/Intent;)V',
    'Lq66;->d(Lny;Lcu1;)Ljava/lang/Object;',
    'Lq66;->a(Lny;Lcu1;)Ljava/lang/Object;',
    'Ljp/co/yahoo/android/weather/feature/widget/manage/WidgetUpdateWorker;->c(Lau1;)Ljava/lang/Object;',
    'Ljp/co/yahoo/android/weather/feature/widget/manage/WidgetUpdateWorker;->e(Lcu1;)Ljava/lang/Object;'
}
actual = {k for k in base if base[k] != single.get(k)}
assert actual == changed, actual ^ changed
added = {k: v for k, v in single.items() if k not in base}
assert added and all(k.startswith(('LHiroLiveSchedule','LHiroLiveRefreshWork','LHiroSharedWidgetLocation')) for k in added),added.keys()
assert all(prior.get(k) == base.get(k) for k in changed | added.keys())
expect=prior | added | {k:single[k] for k in changed}
assert expect == all_patches, [k for k in expect.keys()|all_patches.keys() if expect.get(k)!=all_patches.get(k)]
print(f'Exact expected six methods only across {len(base)} baseline records. {len(added)} extension entries. All {len(expect)} records match four existing selections plus isolated refresh patch.')
