from pathlib import Path
from zipfile import ZipFile,ZipInfo,ZIP_DEFLATED
import sys,hashlib,re,copy
base,overlay,target=map(Path,sys.argv[1:4])
stamp=sys.argv[4]
assert hashlib.sha256(base.read_bytes()).hexdigest()=='b99a4ff4e9c6e1b6a50f5cd7e6a3a7abe6c77f4519afa0626484a3ee0d10a0a7'
mf='META-INF/MANIFEST.MF'
cat='META-INF/hiro-publication/manager-catalog.tsv'
classes=['app/hiro/tiktokfeed/patches/ScrollLayersPatch.class']
with ZipFile(base) as z:
    assert set(classes).isdisjoint(z.namelist())
    manifest=z.read(mf).decode()
    for key,value in [('Description','Stable TikTok 47.4.3 feed rendering during scroll.'),('Version','1.0.487'),('Timestamp',stamp)]:
        manifest,n=re.subn(r'(?m)^'+key+r': [^\r\n]*',key+': '+value,manifest)
        assert n==1
    rows=z.read(cat).decode().splitlines()
    rows.append('com.zhiliaoapp.musically\tTikTok\tスクロール中の文字とアイコンの描画を安定させる')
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
