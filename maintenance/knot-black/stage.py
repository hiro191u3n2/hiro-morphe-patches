from pathlib import Path as P
import zipfile,hashlib,datetime,json,shutil,re
out=P('outgoing')
m=P('Hiro_Morphe_Patches_v'+P('version').read_text().strip()+'.mpp')
dig=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
sources=[P(x) for x in ('version','stamp','name','README.md','notes.md','inputs.sha256','base-android.tsv',
 'build.sh','make-stubs.sh','runtime.sh','pack.sh','pack.py','check-runtime.sh','check-host.sh',
 'apply.sh','matrix.py','bundle_badges.py','stage.py')]
sources.extend(P('verify').rglob('*.py'))
for d in ['api','verify','host','runtime','tools']:
 sources.extend(P(d).rglob('*.java'))
assert len(list(P('runtime').rglob('*.java')))==1
assert len(list(P('host').rglob('*.java')))==1
when=datetime.datetime.fromisoformat(P('stamp').read_text().strip()).timetuple()[:6]
with zipfile.ZipFile(out/'source.zip','w') as z:
 for p in sorted(sources):
  data=p.read_bytes()
  assert not p.is_symlink() and p.suffix in ('','.tsv','.md','.java','.py','.sh','.sha256')
  assert b'/work'+b'space/' not in data and b'/home/'+b'agent/' not in data
  z.writestr(zipfile.ZipInfo(str(p),when),data,compress_type=zipfile.ZIP_DEFLATED,compresslevel=9)
with zipfile.ZipFile(out/'source.zip') as z:
 assert z.testzip() is None
 for p in sources:assert z.read(str(p))==p.read_bytes()
assert (out/'manager-android-catalog.tsv').read_bytes()==P('base-android.tsv').read_bytes()
assert (out/'manager-changes.tsv').read_text()=='updated\tapp.zipper.knot\t'+P('name').read_text().strip()+'\n'
assert P('delta.zst').stat().st_size < 780000
import subprocess
assert subprocess.check_output(['zstd','-q','-d','--long=26','--patch-from=old.mpp','delta.zst','-c'])==m.read_bytes()
with zipfile.ZipFile(m) as z:
 assert z.testzip() is None and z.read('extensions/knot_pure_black.mpe')==P('runtimeDex/classes.dex').read_bytes()
shutil.copyfile('delta.zst',out/'delta.zst')
proof=dict(version=P('version').read_text().strip(),base='1.0.614',base_sha256=dig(P('old.mpp')),sha256=dig(m),upload_bytes=m.stat().st_size,delta_sha256=dig(out/'delta.zst'),source_sha256=dig(out/'source.zip'),sdk=37)
(out/'proof.json').write_text(json.dumps(proof,indent=2)+'\n')
print(json.dumps(proof,indent=2))
notes=P('notes.md').read_text().strip()
badges=(out/'badges.md').read_text().strip()
assert badges=='* `LINEのピュアブラック背景を補正` を更新しました。',badges
(out/'manager-entry.md').write_text('# [1.0.615](https://hiro-morphe-patches.otoha10.chatgpt.site) (2026-12-31)\n\n'+notes+'\n\n'+badges+'\n')
import bundle_badges
bundle_badges.check(bundle_badges.catalog((out/'manager-android-catalog.tsv').read_text()),
 bundle_badges.read_changes(out/'manager-changes.tsv'),proof['version'],(out/'manager-entry.md').read_text())
proof.pop('sdk')
proof['notes']=notes
(out/'candidate.json').write_text(json.dumps(proof,ensure_ascii=False,indent=2)+'\n')
