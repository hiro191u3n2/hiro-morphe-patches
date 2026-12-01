import zipfile,copy,datetime,shutil,pathlib
from pathlib import Path
dt=datetime.datetime.now(datetime.timezone.utc).replace(microsecond=0).isoformat().replace('+00:00','')
Path('build/stamp').write_text(dt)
cname='META-INF/hiro-publication/manager-catalog.tsv'
with zipfile.ZipFile('base.mpp') as old, zipfile.ZipFile('build/Hiro_Morphe_Patches_v1.0.418.mpp','w') as new:
    manifest=old.read('META-INF/MANIFEST.MF').decode().splitlines()
    values={'Version':'1.0.418','Description':'Keep five days of read receipts and show incoming message read times.','Timestamp':dt}
    manifest=[(v.split(': ',1)[0]+': '+values[v.split(': ',1)[0]]) if v.split(': ',1)[0] in values else v for v in manifest]
    cat=old.read(cname).decode().splitlines()+['app.zipper.knot\tKnot\t既読履歴を5日間保存・受信メッセージに既読時刻を表示']
    changed={cname:('\n'.join(sorted(cat))+'\n').encode(),'classes.dex':Path('build/merged.dex').read_bytes(),'META-INF/MANIFEST.MF':('\r\n'.join(manifest)+'\r\n').encode()}
    items=sorted(old.infolist(),key=lambda i:i.header_offset)
    for idx,original in enumerate(items):
        n=original.filename;info=copy.copy(original)
        if n in changed:new.writestr(info,changed[n]);continue
        old.fp.seek(original.header_offset)
        end=items[idx+1].header_offset if idx+1<len(items) else old.start_dir
        new.fp.seek(new.start_dir);info.header_offset=new.fp.tell()
        new.fp.write(old.fp.read(end-original.header_offset));new.start_dir=new.fp.tell()
        new.filelist.append(info);new.NameToInfo[n]=info
    for p in sorted(Path('build/provider').rglob('*.class')):
        new.write(p,p.relative_to('build/provider').as_posix(),compress_type=zipfile.ZIP_DEFLATED)
    new.write('build/rtdex/classes.dex','extensions/knot_read_time.mpe',compress_type=zipfile.ZIP_DEFLATED)
