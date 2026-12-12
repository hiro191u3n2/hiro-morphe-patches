"""Apply the six selected Hiro patches together with Piko's compatible defaults."""
import argparse
import json
from pathlib import Path
import subprocess

HERE = Path(__file__).resolve().parent
HIRO = [
    'NewX: タイムラインのカテゴリ設定を再起動後も保持',
    'NewX: ポストの日時を絶対時間・24時間表記にする',
    'NewX: 表示設定を追加（おすすめ・上下固定・120Hz・表示回数）',
    '件数を省略せず全桁表示',
    'NewX: 動画リンクで元の投稿を開く',
    'NewX: 戻る1回で終了・履歴削除',
]

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--bundle', type=Path, required=True)
parser.add_argument('--out', type=Path, required=True)
parser.add_argument('--apk', type=Path, required=True)
parser.add_argument('--piko', type=Path, required=True)
parser.add_argument('--cli', type=Path, required=True)
parser.add_argument('--name', default='combined')
parser.add_argument('--reverse-order', action='store_true')
parser.add_argument('--clone', action='store_true')
parser.add_argument('--hiro-only', action='store_true')
parser.add_argument('--dry-run', action='store_true')
args = parser.parse_args()
piko = json.loads((HERE / 'piko51-defaults.json').read_text())
if args.clone:
    piko.append('NewX: Clone')
if len(piko) != (52 if args.clone else 51):
    raise ValueError('Unexpected default patch count')
args.out.mkdir(parents=True, exist_ok=True)
command = ['java', '-Xmx2g', '-XX:ActiveProcessorCount=2', '-jar', str(args.cli.resolve()),
           'patch', '--exclusive', '--validate', '--unsigned',
           '-o', str(args.out / (args.name + '.apk')), '-r', str(args.out / (args.name + '-result.json')),
           '-t', str(args.out / (args.name + '-temp'))]
providers = [(args.bundle.resolve(), HIRO if not args.hiro_only else [n for n in HIRO if "表示設定を追加" not in n])]
if not args.hiro_only:
    providers.insert(0, (args.piko.resolve(), piko))
if args.reverse_order:
    providers.reverse()
for path, selected in providers:
    command.extend(['-p', str(path)])
    for name in selected:
        command.extend(['-e', name])
command.append(str(args.apk.resolve()))
(args.out / (args.name + '-profile.json')).write_text(json.dumps({
    'providers': [{'path': str(p), 'patches': names} for p, names in providers],
    'argv': command,
}, ensure_ascii=False, indent=2))
if args.dry_run:
    print(json.dumps(command, ensure_ascii=False, indent=2))
else:
    with (args.out / (args.name + '.log')).open('w') as log:
        subprocess.run(command, stdout=log, stderr=subprocess.STDOUT, check=True)
    result = json.loads((args.out / (args.name + '-result.json')).read_text())
    if not result['success'] or result.get('failedPatches'):
        raise RuntimeError('Patching result contains errors')
    print(json.dumps(result, ensure_ascii=False, indent=2))
