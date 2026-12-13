from pathlib import Path
from zipfile import ZipFile,ZipInfo,ZIP_DEFLATED
import sys,hashlib,re,copy
base,overlay,target=map(Path,sys.argv[1:4])
stamp=sys.argv[4]
assert hashlib.sha256(base.read_bytes()).hexdigest()=='9edc14018dd988f364e5e5734ddd5c4b9ab3f5da3bafaa92d51ec447c345e289'
mf='META-INF/MANIFEST.MF'
cat='META-INF/hiro-publication/manager-catalog.tsv'
classes=['app/hiro/mxplay/patches/'+key+'.class' for key in ['MxPlaybackPatch','MxPlaybackPatch$Stream','Payload']]
with ZipFile(base) as z:
    assert set(classes).isdisjoint(z.namelist())
    manifest=z.read(mf).decode()
    for key,value in [('Description','MX Player Pro playback, seeking and video frame rate on Galaxy S26 Ultra.'),('Version','1.0.485'),('Timestamp',stamp)]:
        manifest,n=re.subn(r'(?m)^'+key+r': [^\r\n]*',key+': '+value,manifest)
        assert n==1
    rows=z.read(cat).decode().splitlines()
    titles=re.findall(r'Payload\.\w+,\s*"([^"]+)"', Path("MxPlaybackPatch.java").read_text())
    assert len(set(titles))==3
    rows.extend('com.mxtech.videoplayer.pro\tMX Player Pro\t'+t for t in titles)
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
