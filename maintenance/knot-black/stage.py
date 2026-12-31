from pathlib import Path as P
import zipfile,hashlib,datetime,json,shutil,re
out=P('outgoing')
m=P('Hiro_Morphe_Patches_v'+P('version').read_text().strip()+'.mpp')
dig=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
sources=[p for p in P('.').iterdir() if p.is_file() and not p.is_symlink() and (p.suffix in ('.sh','.py','.tsv','.md','.sha256') or p.name in ('version','stamp','name'))]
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
assert P('delta.zst').stat().st_size < 780000
shutil.copyfile('delta.zst',out/'delta.zst')
proof=dict(version=P('version').read_text().strip(),base='1.0.613',base_sha256=dig(P('old.mpp')),sha256=dig(m),upload_bytes=m.stat().st_size,delta_sha256=dig(out/'delta.zst'),source_sha256=dig(out/'source.zip'),sdk=37)
(out/'proof.json').write_text(json.dumps(proof,indent=2)+'\n')
print(json.dumps(proof,indent=2))
notes=P('notes.md').read_text().strip()
badges=(out/'badges.md').read_text().strip()
assert badges=='* **Knot:** 「LINEのピュアブラック背景を補正」を追加しました。',badges
(out/'manager-entry.md').write_text('# [1.0.614](https://hiro-morphe-patches.otoha10.chatgpt.site) (2026-12-31)\n\n'+notes+'\n\n'+badges+'\n')
proof.pop('sdk')
proof['notes']=notes
(out/'candidate.json').write_text(json.dumps(proof,ensure_ascii=False,indent=2)+'\n')
