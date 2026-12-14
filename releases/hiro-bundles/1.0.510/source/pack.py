from pathlib import Path
from zipfile import ZipFile,ZipInfo,ZIP_DEFLATED
import sys,hashlib,re,copy
base,overlay,target=map(Path,sys.argv[1:4])
stamp=sys.argv[4]
assert hashlib.sha256(base.read_bytes()).hexdigest()=='f8a0f29b41950a5315a35aa417f4af531bd37dfc0ac3ed37ed19f0c09d826930'
mf='META-INF/MANIFEST.MF'
classes=['app/hiro/oneback/patches/'+key+'.class' for key in ['OneBackPatch','OneBackPatch$3']]
classes+=['app/hiro/instagram/links/patches/IncomingMediaLinks.class']
new=['app/hiro/oneback/patches/Instagram458Patch.class','extensions/instagram458.mpe']
with ZipFile(base) as z:
    assert set(new).isdisjoint(z.namelist()) and set(classes)<=set(z.namelist())
    manifest=z.read(mf).decode()
    for key,value in [('Description','Instagram 458.0.0.58.163 Back and media links.'),('Version','1.0.510'),('Timestamp',stamp)]:
        manifest,n=re.subn(r'(?m)^'+key+r': [^\r\n]*',key+': '+value,manifest)
        assert n==1
    changes={mf:manifest.encode(),'classes.dex':(overlay/'classes.dex').read_bytes(),
             'META-INF/hiro-instagram-incoming/source/IncomingMediaLinks.java':Path('provider/IncomingMediaLinks.java').read_bytes()}
    changes.update({c:(overlay/c).read_bytes() for c in classes})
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
        for cl in new:
            i=ZipInfo(cl,(2026,12,14,0,0,0))
            w.writestr(i,(overlay/cl).read_bytes(),compress_type=ZIP_DEFLATED,compresslevel=9)
    with ZipFile(target) as w:
        assert w.namelist()==z.namelist()+new and w.testzip() is None
        assert set(changes)>={n for n in z.namelist() if w.read(n)!=z.read(n)}
print(hashlib.sha256(target.read_bytes()).hexdigest(),target)
