from pathlib import Path
from zipfile import ZipFile,ZIP_DEFLATED
from copy import copy
import datetime,os,io
b=Path('build');version=os.environ['VERSION']
stamp=datetime.datetime.now(datetime.timezone.utc).replace(tzinfo=None,microsecond=0).isoformat()
(b/'stamp').write_text(stamp)
resources=io.BytesIO()
with ZipFile(resources,'w',compression=ZIP_DEFLATED) as out:
 for f in sorted(Path('src/resources/res').rglob('*')):
  if f.is_file():out.write(f,f.relative_to('src/resources'))
catalog='META-INF/hiro-publication/manager-catalog.tsv'
with ZipFile(os.environ['BASE_MPP']) as z, ZipFile(b/f'Hiro_Morphe_Patches_v{version}.mpp','w') as out:
 notes={'Version':version,'Timestamp':stamp,'Description':'Add a portrait amber volume widget and screen-aware volume monitoring.'}
 manifest=z.read('META-INF/MANIFEST.MF').decode().splitlines()
 rows=z.read(catalog).decode().splitlines()+['it.braincrash.volumeace\tVolume Ace\t縦型アンバーウィジェットと省電力リアルタイム更新']
 changes={'META-INF/MANIFEST.MF':('\r\n'.join(k+': '+notes[k] if (k:=line.partition(': ')[0]) in notes else line for line in manifest)+'\r\n').encode(),catalog:('\n'.join(sorted(rows))+'\n').encode(),'classes.dex':(b/'merged.dex').read_bytes(),'extensions/volume_ace_res.zip':resources.getvalue(),'extensions/volume_ace.mpe':(b/'rdex/classes.dex').read_bytes()}
 for p in (b/'provider').rglob('*.class'):changes[p.relative_to(b/'provider').as_posix()]=p.read_bytes()
 for e in z.infolist():out.writestr(copy(e),changes.pop(e.filename) if e.filename in changes else z.read(e))
 for name,data in changes.items():out.writestr(name,data,compress_type=ZIP_DEFLATED)
