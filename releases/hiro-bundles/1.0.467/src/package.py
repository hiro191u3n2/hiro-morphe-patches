"""Build and verify the aggregate from the published 1.0.466 archive."""
from pathlib import Path
from zipfile import ZipFile
import re, hashlib, sys, shutil, os, subprocess, datetime
base, work=map(Path,sys.argv[1:])
version='1.0.467'
stamp='2026-12-12T06:09:00'
removed="通話中の別着信を通常の呼び出しにする"
assert hashlib.sha256(base.read_bytes()).hexdigest()=='c7f80cf3c1b10d253de58cb042827c2e93a5859467534fafd0af98a5ec5c3df7'
deleted={'app/hiro/knot/patches/CallRingPatch.class','extensions/knot_call_ring.mpe'}
cat='META-INF/hiro-publication/manager-catalog.tsv'
man='META-INF/MANIFEST.MF'
def run(*cmd,**kw):
 return subprocess.run(cmd,check=True,**kw)
def rows(path):
 return run('java','-cp',os.environ['CLI']+':'+str(work/'qa'),'BundleCatalog',path,stdout=subprocess.PIPE).stdout.decode().splitlines()
with ZipFile(base) as old:
 manifest=old.read(man).decode()
 for k,v in {'Version':version,'Timestamp':stamp,'Description':'Knot 3.3.0 compatibility and native incoming call handling.'}.items():
  manifest,n=re.subn('^'+k+': [^\r\n]+',k+': '+v,manifest,flags=re.M)
  assert n==1
 catalog=old.read(cat).decode().splitlines()
 catalog.remove('app.zipper.knot\tKnot\t'+removed)
 data={cat:('\n'.join(catalog)+'\n').encode(),man:manifest.encode(),'classes.dex':(work/'merged.dex').read_bytes()}
 providers=work/'providers'
 data.update({str(f.relative_to(providers)):f.read_bytes() for f in providers.rglob('*.class')})
 data.update({'extensions/'+f.name:f.read_bytes() for f in (work/'ext').glob('*.mpe')})
 assert len(data)==3+13+5 and set(data)|deleted<=set(old.namelist())
 out=work/f'Hiro_Morphe_Patches_v{version}.mpp'
 shutil.copyfile(base,out)
 overlay=work/'overlay'
 epoch=datetime.datetime.fromisoformat(stamp).replace(tzinfo=datetime.timezone.utc).timestamp()
 for name,blob in data.items():
  f=overlay/name
  f.parent.mkdir(exist_ok=True,parents=True)
  f.write_bytes(blob)
  os.utime(f,(epoch,epoch))
 run('zip','-qd',out,*sorted(deleted))
 run('zip','-qX',out,*sorted(data),cwd=overlay,env=dict(os.environ,TZ='UTC'))
 with ZipFile(out) as new:
  assert not new.testzip() and len(new.namelist())==len(set(new.namelist()))
  assert set(new.namelist())==set(old.namelist())-deleted
  for key in new.namelist():
   assert new.read(key)==(data[key] if key in data else old.read(key)),key
  print('Unchanged archive entries:',len(new.namelist())-len(data))
 assert rows(out)==catalog
 print(out.name,out.stat().st_size,hashlib.sha256(out.read_bytes()).hexdigest())
