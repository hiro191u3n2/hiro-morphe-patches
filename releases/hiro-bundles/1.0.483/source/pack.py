from pathlib import Path
from zipfile import ZipFile,ZipInfo,ZIP_DEFLATED
import sys,hashlib,re,copy
base,overlay,target=map(Path,sys.argv[1:4])
stamp=sys.argv[4]
assert hashlib.sha256(base.read_bytes()).hexdigest()=='d4e46ce2ac7ae26cd12fe682c2071be1e88a7c3d0a34a088d17e3eafe70e0976'
mf='META-INF/MANIFEST.MF'
cat='META-INF/hiro-publication/manager-catalog.tsv'
cl='app/hiro/lockfree/patches/MediaQueuePatch.class'
with ZipFile(base) as z:
    assert cl not in z.namelist()
    manifest=z.read(mf).decode()
    for key,value in [('Description','Android 17 MessageQueue for four additional apps.'),('Version','1.0.483'),('Timestamp',stamp)]:
        manifest,n=re.subn(r'(?m)^'+key+r': [^\r\n]*',key+': '+value,manifest)
        assert n==1
    rows=z.read(cat).decode().splitlines()
    for pkg,name,label in [
        ('com.zhiliaoapp.musically','TikTok','TikTok'),
        ('com.amazon.mShop.android.shopping','Amazon Shopping','Amazon ショッピング'),
        ('com.mxtech.videoplayer.pro','MX Player Pro','MX Player Pro'),
        ('jp.co.yahoo.android.weather.type1','Yahoo!天気','Yahoo!天気'),
    ]:
        rows.append(pkg+'\t'+name+'\tロックフリーMessageQueueを有効化（'+label+'）')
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
        i=ZipInfo(cl,(2026,12,13,0,0,0))
        w.writestr(i,(overlay/cl).read_bytes(),compress_type=ZIP_DEFLATED,compresslevel=9)
    with ZipFile(target) as w:
        assert w.namelist()==z.namelist()+[cl] and w.testzip() is None
        assert set(changes)=={n for n in z.namelist() if w.read(n)!=z.read(n)}
print(hashlib.sha256(target.read_bytes()).hexdigest(),target)
