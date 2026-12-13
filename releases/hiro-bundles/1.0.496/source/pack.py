from pathlib import Path
from zipfile import ZipFile
import sys,hashlib,re,copy,subprocess
base,overlay,target=map(Path,sys.argv[1:4])
version,stamp,classpath=sys.argv[4:7]
mf='META-INF/MANIFEST.MF'
cat='META-INF/hiro-publication/manager-catalog.tsv'
extras=sorted(i.relative_to(overlay).as_posix() for i in overlay.rglob('*') if i.is_file() and i.suffix in ('.class','.mpe'))
with ZipFile(base) as z:
    drop=set(Path('retired-classes.txt').read_text().splitlines())
    drop.update('extensions/hiro_tiktok_'+n+'.mpe' for n in ('feed_position','japanese','link_direct'))
    assert len(drop)==55 and drop <= set(z.namelist())
    assert len(extras)==2 and set(extras) <= set(z.namelist()) - drop
    manifest=z.read(mf).decode()
    for key,value in [('Description','Only current global TikTok 48.1.3 selections.'),('Version',version),('Timestamp',stamp)]:
        manifest,n=re.subn(r'(?m)^'+key+r': [^\r\n]*',key+': '+value,manifest)
        assert n==1
    changes={mf:manifest.encode(),'classes.dex':(overlay/'classes.dex').read_bytes()}
    changes.update({k:(overlay/k).read_bytes() for k in extras})
    def emit():
        with ZipFile(target,'w',compresslevel=9) as w:
            items=z.infolist()
            for i,end in zip(items,[i.header_offset for i in items[1:]]+[z.start_dir]):
                if i.filename in drop: continue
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
    changes[cat]=read_catalog()
    prev=z.read(cat).decode().splitlines()
    cur=changes[cat].decode().splitlines()
    prefix='com.zhiliaoapp.musically\t'
    old={x for x in prev if x.startswith(prefix) and not x.endswith('（TikTok 48.1.3）')}
    assert len(old)==13 and set(cur)==set(prev)-old
    assert sum(x.startswith(prefix) for x in cur)==13
    emit()
    assert changes[cat]==read_catalog()
    with ZipFile(target) as w:
        assert w.namelist()==[n for n in z.namelist() if n not in drop] and w.testzip() is None
        assert set(changes)=={n for n in w.namelist() if w.read(n)!=z.read(n)}
print(hashlib.sha256(target.read_bytes()).hexdigest(),target)
