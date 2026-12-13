from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED
import sys,hashlib,re,copy,subprocess
base,overlay,target=map(Path,sys.argv[1:4])
version,stamp,classpath=sys.argv[4:7]
mf='META-INF/MANIFEST.MF'
cat='META-INF/hiro-publication/manager-catalog.tsv'
extras=sorted(i.relative_to(overlay).as_posix() for i in overlay.rglob('*') if i.is_file() and i.suffix in ('.class','.mpe'))
with ZipFile(base) as z:
    assert set(extras).isdisjoint(z.namelist())
    manifest=z.read(mf).decode()
    for key,value in [('Description','TikTok 48.1.3 compatibility and Metra 0.11.0 integration.'),('Version',version),('Timestamp',stamp)]:
        manifest,n=re.subn(r'(?m)^'+key+r': [^\r\n]*',key+': '+value,manifest)
        assert n==1
    changes={mf:manifest.encode(),'classes.dex':(overlay/'classes.dex').read_bytes()}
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
            for name in extras:
                i=ZipInfo(name,(2026,12,13,0,0,0))
                w.writestr(i,(overlay/name).read_bytes(),compress_type=ZIP_DEFLATED,compresslevel=9)
    emit()
    def read_catalog():
        return subprocess.check_output(['java','-Xmx240m','-cp',classpath,'BundleCatalog',str(target)])
    changes[cat]=read_catalog()
    prev=z.read(cat).decode().splitlines()
    cur=changes[cat].decode().splitlines()
    added=set(cur)-set(prev)
    print('\n'.join(sorted(added)))
    assert set(prev)<=set(cur) and len(added)==13 and all(x.startswith('com.zhiliaoapp.musically\t') and '48.1.3' in x for x in added)
    emit()
    assert changes[cat]==read_catalog()
    with ZipFile(target) as w:
        assert w.namelist()==z.namelist()+extras and w.testzip() is None
        assert set(changes)=={n for n in z.namelist() if w.read(n)!=z.read(n)}
print(hashlib.sha256(target.read_bytes()).hexdigest(),target)
