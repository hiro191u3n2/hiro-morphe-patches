from pathlib import Path
from zipfile import ZipFile,ZIP_DEFLATED
from copy import copy
import sys,datetime,subprocess as sp,hashlib
b=Path('next/build'); v='1.0.435'; cold='extensions/knot_cold_start.mpe'; head='extensions/knot_header_visibility.mpe'
provider='app/hiro/knot/patches/ColdStartPatch.class'
stamp=datetime.datetime.now(datetime.timezone.utc).replace(microsecond=0,tzinfo=None).isoformat()
(b/'stamp').write_text(stamp)
with ZipFile('build/Hiro_Morphe_Patches_v1.0.434.mpp') as old:
 changes={provider:(b/'provider'/provider).read_bytes()}
 for key,dex,repl in [('classes.dex','pdex',['Lapp/hiro/knot/patches/ColdStartPatch']),(head,'hdex',['Lapp/zipper/knot/HomeHeader']),(cold,'rdex',[])]:
  orig=b/(dex+'-old.dex'); new=b/(dex+'-new.dex');orig.write_bytes(old.read(key))
  sp.run(['java','-Xmx650m','-cp',sys.argv[1],'qa/Merge.java',orig,b/dex/'classes.dex',new,*repl],check=True)
  changes[key]=new.read_bytes()
 name='META-INF/MANIFEST.MF'
 meta={'Version':v,'Timestamp':stamp,'Description':'Load the active Knot locale first and scope LINE Home visibility work to its components.'}
 changes[name]=('\r\n'.join(k+': '+meta[k] if (k:=s.partition(': ')[0]) in meta else s for s in old.read(name).decode().splitlines())+'\r\n').encode()
 path=b/f'Hiro_Morphe_Patches_v{v}.mpp'
 with ZipFile(path,'w') as out:
  for e in old.infolist():out.writestr(copy(e),changes[e.filename] if e.filename in changes else old.read(e))
 with ZipFile(path) as out:
  assert out.testzip() is None and set(out.namelist())==set(old.namelist())
  assert {n for n in old.namelist() if old.read(n)!=out.read(n)}==set(changes)
 print(len(changes),'changed entries;',hashlib.sha256(path.read_bytes()).hexdigest())
