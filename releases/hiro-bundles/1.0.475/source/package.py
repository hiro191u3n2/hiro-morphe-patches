"""Build and verify the aggregate from the published 1.0.474 archive."""
from pathlib import Path
from zipfile import ZipFile
import re, hashlib, sys, shutil, os, subprocess, datetime
base, work=map(Path,sys.argv[1:3])
version='1.0.475'
stamp=sys.argv[3]
assert hashlib.sha256(base.read_bytes()).hexdigest()=='c521a1198c0e039dcf5566b0d5e159edf1150e30e0c9ab553850e780678a6f44'
cat='META-INF/hiro-publication/manager-catalog.tsv'
man='META-INF/MANIFEST.MF'
def run(*cmd,**kw):
 return subprocess.run(cmd,check=True,**kw)
def rows(path):
 return run('java','-cp',os.environ['CLI']+':'+str(work/'qa'),'BundleCatalog',path,stdout=subprocess.PIPE).stdout.decode().splitlines()
with ZipFile(base) as old:
 manifest=old.read(man).decode()
 for k,v in {'Version':version,'Timestamp':stamp,'Description':'Inline hiro badge for Knot settings.'}.items():
  manifest,n=re.subn('^'+k+': [^\r\n]+',k+': '+v,manifest,flags=re.M)
  assert n==1
 catalog=old.read(cat).decode().splitlines()
 data={man:manifest.encode(),'classes.dex':(work/'merged.dex').read_bytes()}
 providers=work/'providers'
 data.update({str(f.relative_to(providers)):f.read_bytes() for f in providers.rglob('*.class')})
 data.update({'extensions/'+f.name:f.read_bytes() for f in (work/'ext').glob('*.mpe')})
 added={'extensions/knot_hiro_badge.mpe','app/hiro/knot/patches/BadgeSupport.class'}
 assert len(data)==17 and set(data)-set(old.namelist())==added
 out=work/f'Hiro_Morphe_Patches_v{version}.mpp'
 shutil.copyfile(base,out)
 overlay=work/'overlay'
 epoch=datetime.datetime.fromisoformat(stamp).replace(tzinfo=datetime.timezone.utc).timestamp()
 for name,blob in data.items():
  f=overlay/name
  f.parent.mkdir(exist_ok=True,parents=True)
  f.write_bytes(blob)
  os.utime(f,(epoch,epoch))
 run('zip','-qX',out,*sorted(data),cwd=overlay,env=dict(os.environ,TZ='UTC'))
 with ZipFile(out) as new:
  assert not new.testzip() and len(new.namelist())==len(set(new.namelist()))
  assert set(new.namelist())==set(old.namelist())|added
  for key in new.namelist():
   assert new.read(key)==(data[key] if key in data else old.read(key)),key
  print('Unchanged archive entries:',len(new.namelist())-len(data))
 assert rows(out)==rows(base)==catalog
 print(out.name,out.stat().st_size,hashlib.sha256(out.read_bytes()).hexdigest())
