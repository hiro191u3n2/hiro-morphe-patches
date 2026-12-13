from pathlib import Path
from zipfile import ZipFile
import sys,hashlib,re,copy,subprocess
base,overlay,target=map(Path,sys.argv[1:4])
version,stamp,classpath=sys.argv[4:7]
mf='META-INF/MANIFEST.MF'
cat='META-INF/hiro-publication/manager-catalog.tsv'
extras=sorted(i.relative_to(overlay).as_posix() for i in overlay.rglob('*') if i.is_file() and i.suffix in ('.class','.mpe'))
with ZipFile(base) as z:
    match='app/hiro/oneback/patches/TikTokBack4813Patch'
    assert len(extras)==7 and set(extras)=={x for x in z.namelist() if x.startswith(match)}
    manifest=z.read(mf).decode()
    for key,value in [('Description','TikTok 48.1.3 Back and feed tab compatibility.'),('Version',version),('Timestamp',stamp)]:
        manifest,n=re.subn(r'(?m)^'+key+r': [^\r\n]*',key+': '+value,manifest)
        assert n==1
    changes={mf:manifest.encode(),'classes.dex':(overlay/'classes.dex').read_bytes()}
    changes.update({k:(overlay/k).read_bytes() for k in extras if z.read(k)!=(overlay/k).read_bytes()})
    def emit():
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
    emit()
    def read_catalog():
        return subprocess.check_output(['java','-Xmx240m','-cp',classpath,'BundleCatalog',str(target)])
    assert z.read(cat)==read_catalog()
    with ZipFile(target) as w:
        assert w.namelist()==z.namelist() and w.testzip() is None
        assert set(changes)=={n for n in w.namelist() if w.read(n)!=z.read(n)}
        assert match+'.class' in changes
print(hashlib.sha256(target.read_bytes()).hexdigest(),target)
