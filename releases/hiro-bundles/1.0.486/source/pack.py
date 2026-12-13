from pathlib import Path
from zipfile import ZipFile,ZipInfo,ZIP_DEFLATED
import sys,hashlib,re,copy
base,overlay,target=map(Path,sys.argv[1:4])
stamp=sys.argv[4]
assert hashlib.sha256(base.read_bytes()).hexdigest()=='f9254f8fbb6efbe0465c53e4dee2d7960b838cc148875b805dc594f61d37855f'
mf='META-INF/MANIFEST.MF'
cat='META-INF/hiro-publication/manager-catalog.tsv'
classes=['app/hiro/tiktokfeed/patches/FeedFlickerPatch.class','app/hiro/tiktokfeed/patches/FeedFlickerPatch$Extension.class','extensions/hiro_tiktok_feed_position.mpe']
with ZipFile(base) as z:
    assert set(classes).isdisjoint(z.namelist())
    manifest=z.read(mf).decode()
    for key,value in [('Description','Stabilize lower-left TikTok 47.4.3 feed text.'),('Version','1.0.486'),('Timestamp',stamp)]:
        manifest,n=re.subn(r'(?m)^'+key+r': [^\r\n]*',key+': '+value,manifest)
        assert n==1
    rows=z.read(cat).decode().splitlines()
    rows.append('com.zhiliaoapp.musically\tTikTok\tスクロール時の左下の文字のちらつきを防ぐ（TikTok 47.4.3）')
    changes={mf:manifest.encode(),cat:(''.join(s+'\n' for s in sorted(rows))).encode(),'classes.dex':(overlay/'classes.dex').read_bytes()}
    with ZipFile(target,'w',compresslevel=9) as w:
        items=z.infolist()
        for i,end in zip(items,[i.header_offset for i in items[1:]]+[z.start_dir]):
            clone=copy.copy(i)
            if i.filename in changes:
                w.writestr(clone,changes[i.filename],compresslevel=9)
                continue
            z.fp.seek(i.header_offset)
            clone.header_offset=w.fp.tell()
            data=z.fp.read(end-i.header_offset)
            assert data[:4]==b'PK\x03\x04' and len(data)==end-i.header_offset
            w.fp.write(data)
            w.filelist.append(clone)
            w.NameToInfo[i.filename]=clone
            w.start_dir=w.fp.tell()
            w._didModify=True
        for cl in classes:
            i=ZipInfo(cl,(2026,12,13,0,0,0))
            w.writestr(i,(overlay/cl).read_bytes(),compress_type=ZIP_DEFLATED,compresslevel=9)
    with ZipFile(target) as w:
        assert w.namelist()==z.namelist()+classes and w.testzip() is None
        assert set(changes)=={n for n in z.namelist() if w.read(n)!=z.read(n)}
print(hashlib.sha256(target.read_bytes()).hexdigest(),target)
