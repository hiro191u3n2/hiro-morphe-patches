import hashlib,json,shutil,zipfile
from pathlib import Path as P
out=P('outgoing')
out.mkdir(exist_ok=True)
f=next(P('.').glob('Hiro_Morphe_Patches_v*.mpp'))
digest=lambda path:hashlib.sha256(path.read_bytes()).hexdigest()
for existing in out.glob('delta.zst*'): existing.unlink()
raw=P('delta.zst').read_bytes()
parts=[]
if len(raw)<780000:
 shutil.copyfile('delta.zst',out/'delta.zst')
else:
 for n,start in enumerate(range(0,len(raw),600000)):
  part=out/('delta.zst.%02d'%n)
  part.write_bytes(raw[start:start+600000])
  parts.append(digest(part))
with zipfile.ZipFile(out/'source.zip','w',compression=zipfile.ZIP_DEFLATED) as z:
 for path in sorted([f for f in P('.').rglob('*') if f.is_file() and f.suffix!='.dex' and (f.parts[0] in ['api','probe','host','runtime','tools','extra','stock'] or f.name in ['build.sh','apply.sh','pack.py','version','stamp','assemble-probe.sh','verify-probe.sh','run.sh','stage.py','audit.sh','proofcheck.sh','base.tsv','bundle_badges.py'])]):
  z.write(path)
data=dict(version=P('version').read_text().strip(),base='1.0.595',base_sha256=digest(P('old.mpp')),sha256=digest(f),upload_bytes=f.stat().st_size,delta_sha256=digest(P('delta.zst')),source_sha256=digest(out/'source.zip'),sdk=37)
if parts:data['delta_parts']=parts
(out/'proof.json').write_text(json.dumps(data,indent=2)+'\n')
print(data)
import subprocess
base=P("base.tsv").read_text().splitlines()
cat=out/"manager-android-catalog.tsv"
cat.write_bytes(P('base.tsv').read_bytes())
assert set(P("qa/new.tsv").read_text().splitlines())<=set(cat.read_text().splitlines())
changes=out/"manager-changes.tsv"
targets=[s.split('\t')[2] for s in base if s.startswith('app.zipper.knot\t')]
assert len(targets)==len(set(targets))==20
for t in targets: assert 'app.zipper.knot\tKnot\t'+t in base
changes.write_text(''.join('updated\tapp.zipper.knot\t'+t+'\n' for t in targets) )
b=subprocess.check_output(["python3","bundle_badges.py",cat,changes],text=True)
print(b)
(out/"badges.md").write_text(b)
