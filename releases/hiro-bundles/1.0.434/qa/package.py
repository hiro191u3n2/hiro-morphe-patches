import hashlib,datetime,sys,subprocess
from pathlib import Path
from zipfile import ZipFile,ZIP_DEFLATED
from copy import copy
base,version,morphe=map(str,sys.argv[1:])
w=Path('build'); name='完全終了後のLINEの起動を高速化'
sha=lambda b:hashlib.sha256(b).hexdigest()
with ZipFile(base) as z:
 catalog='META-INF/hiro-publication/manager-catalog.tsv';order='extensions/knot_fixed_talk_order.mpe'
 (w/'base.dex').write_bytes(z.read('classes.dex'));(w/'old-order.dex').write_bytes(z.read(order))
 run=['java','-Xmx650m','-cp',morphe,'qa/Merge.java']
 subprocess.run(run+[w/'base.dex',w/'pdex/classes.dex',w/'all-providers.dex'],check=True)
 subprocess.run(run+[w/'old-order.dex',w/'odex/classes.dex',w/'order-runtime.dex','Lapp/zipper/knot/FixedTalkOrderOption'],check=True)
 stamp=datetime.datetime.now(datetime.timezone.utc).replace(tzinfo=None,microsecond=0).isoformat()
 (w/'stamp').write_text(stamp)
 meta={'Version':version,'Timestamp':stamp,'Description':'Reduce LINE cold-start work for chat ordering, media and the verified 26.19.2 mapping.'}
 manifest='\r\n'.join(k+': '+meta[k] if (k:=s.partition(': ')[0]) in meta else s for s in z.read('META-INF/MANIFEST.MF').decode().splitlines())+'\r\n'
 cat=z.read(catalog).decode().splitlines();addition='app.zipper.knot\tKnot\t'+name;assert addition not in cat
 entries={'META-INF/MANIFEST.MF':manifest.encode(),catalog:('\n'.join(sorted(cat+[addition]))+'\n').encode(),'classes.dex':(w/'all-providers.dex').read_bytes(),order:(w/'order-runtime.dex').read_bytes(),'extensions/knot_cold_start.mpe':(w/'cdex/classes.dex').read_bytes()}
 for file in (w/'provider').rglob('*.class'): entries[file.relative_to(w/'provider').as_posix()]=file.read_bytes()
 path=w/f'Hiro_Morphe_Patches_v{version}.mpp'
 with ZipFile(path,'w') as out:
  for entry in z.infolist():out.writestr(copy(entry),entries.pop(entry.filename) if entry.filename in entries else z.read(entry))
  for n,b in entries.items():out.writestr(n,b,compress_type=ZIP_DEFLATED)
 with ZipFile(path) as out:
  assert out.testzip() is None
  diff=[n for n in z.namelist() if z.read(n)!=out.read(n)]
  assert set(diff)=={'META-INF/MANIFEST.MF',catalog,'classes.dex',order}
  print('unchanged entries',len(z.namelist())-len(diff), 'sha256',sha(path.read_bytes()))
