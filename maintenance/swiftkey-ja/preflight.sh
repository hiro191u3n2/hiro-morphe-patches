set -eu
tmp="$1"
folder=releases/swiftkey-bundles/2.1.71
mkdir -p "$folder" "$tmp/approved"
cp releases/swiftkey-bundles/2.1.70/manager-android-catalog.tsv "$folder/"
cp releases/swiftkey-bundles/2.1.70/manager-changes.tsv "$folder/"
cp "$tmp/delta.zst" "$folder/"
python3 - "$tmp" <<'PY'
from pathlib import Path
import json, sys
source=Path("releases/swiftkey-release.json")
current=json.loads(source.read_text())
info=json.loads((Path(sys.argv[1])/"pack.log").read_text().splitlines()[-1])
assert current['version']==info['base']=="2.1.70" and info['base_sha256']==current['sha256']
cfg={k:info[k] for k in ['version','base','base_sha256','sha256','upload_bytes','delta_sha256']}
assert cfg['version']=="2.1.71" and info['replay_verified'] and info['delta_bytes']<80000000
cfg['notes']=Path('maintenance/swiftkey-ja/notes.txt').read_text().strip()
source.write_text(json.dumps(cfg,ensure_ascii=False,indent=2)+'\n')
entry=Path('releases/swiftkey-bundles/2.1.71/manager-entry.md')
entry.write_text("# [2.1.71](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.1.71) (2027-01-02)\n\n"+cfg["notes"]+"\n\n")
PY
python3 maintenance/publication/bundle_badges.py "$folder/manager-android-catalog.tsv" "$folder/manager-changes.tsv" >> "$folder/manager-entry.md"
python3 maintenance/publication/publish_swiftkey.py --verify-only --base-mpp "$tmp/base.mpp"
cp releases/swiftkey-release.json "$folder/"* "$tmp/approved/"
