"""Apply partial selections to the supported APK and check for cross-selection changes."""
import argparse
import itertools
import os
from pathlib import Path
import subprocess
import sys

OPTIONS = {
    'card': '現在の天気ウィジェットの気温を大きく表示',
    'schedule': '画面点灯中に現在の天気を10分ごとに更新',
    'sizes': '現在の天気ウィジェットの文字崩れを補正',
}

def records(path):
    return dict(line.split('\t', 1) for line in path.read_text().splitlines())

def main():
    arg = argparse.ArgumentParser(description=__doc__)
    for name in ('source', 'cli', 'apk', 'bundle', 'work'):
        arg.add_argument('--'+name, type=Path, required=True)
    for name in ('baseline', 'singles', 'all'):
        arg.add_argument('--'+name, type=Path)
    arg.add_argument('--check-only', action='store_true', help='Verify already patched pairs')
    args = arg.parse_args()
    if args.check_only and not args.baseline:
        arg.error('--check-only requires --baseline, --singles and --all')
    if args.baseline and not (args.singles and args.all):
        arg.error('Supply --singles and --all together with --baseline')
    args.work.mkdir(parents=True, exist_ok=True)
    os.environ['XDG_DATA_HOME'] = str(args.work/'morphe-data')
    qascripts = args.source/'scripts'
    sys.path.insert(0, str(qascripts))
    from check_profiles import validate
    from zipfile import ZipFile
    if args.baseline:
        run_names = {'card': 'single', 'schedule': 'schedule', 'sizes': 'sizes'}
        singles = {name: records(args.singles / f'applied-{run_name}' / 'methods.tsv')
                   for name, run_name in run_names.items()}
        full = records(args.all/'methods.tsv')
        original_path = args.work/'original.tsv'
        subprocess.run(['java', '-Xmx220m', '-XX:+UseSerialGC', '-cp',
                        str(args.cli) + os.pathsep + str(qascripts),
                        'CheckMethods', str(args.apk), str(original_path)], check=True)
        original = records(original_path)
    for pair in itertools.combinations(OPTIONS, 2):
        label = '-'.join(pair)
        dest = args.work/label
        if not args.check_only:
            command = [sys.executable, str(qascripts/'run_patch.py'), str(args.cli),
                       str(args.bundle), str(args.apk), str(dest), *(OPTIONS[k] for k in pair)]
            subprocess.run(command, check=True, cwd=args.source)
        if not args.baseline:
            continue
        control = args.baseline/label
        actual = records(dest/'methods.tsv')
        previous = records(control/'methods.tsv')
        untouched = set()
        combined = set()
        for key in actual.keys()|original.keys()|previous.keys()|singles[pair[0]].keys()|singles[pair[1]].keys():
            implementations = [singles[k].get(key) for k in pair if singles[k].get(key) != original.get(key)]
            if not implementations:
                want = original.get(key)
                untouched.add(key)
            elif len(set(implementations)) == 1:
                want = implementations[0]
            else:
                # The common Yahoo method has injections from both selections. Compare with
                # the independently built full application, which contains those same hooks.
                want = full.get(key)
                combined.add(key)
            assert actual.get(key) == want, (pair, key, actual.get(key), want)
        with ZipFile(control/'patched.apk') as prev, ZipFile(dest/'patched.apk') as out:
            def static(z):
                return {n for n in z.namelist() if not (n.startswith('classes') and n.endswith('.dex'))}
            assert static(prev)==static(out)
            profiles={'assets/art-profile/baseline.prof','assets/dexopt/baseline.prof','assets/dexopt/baseline.profm'}
            assert all(prev.read(n)==out.read(n) for n in static(out)-profiles)
            assert validate(prev)==validate(out)
        changes=sum(previous.get(k)!=actual.get(k) for k in previous.keys()|actual.keys())
        print(f'{label}: {changes} changed DEX records vs prior, {len(untouched)} match original or absent, {len(combined)} shared methods match full configuration',flush=True)
if __name__=='__main__':
    main()
