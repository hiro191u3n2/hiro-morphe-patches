from datetime import datetime
from pathlib import Path
from zipfile import ZipFile
import sys,hashlib,re,copy,subprocess
base,overlay,target=map(Path,sys.argv[1:4])
version,stamp,classpath=sys.argv[4:7]
mf='META-INF/MANIFEST.MF'
cat='META-INF/hiro-publication/manager-catalog.tsv'
ext='extensions/knot_recall.mpe'
with ZipFile(base) as z:
    assert ext not in z.namelist()
    manifest=z.read(mf).decode()
    for key,value in [('Description','Knot recall display options.'),('Version',version),('Timestamp',stamp)]:
        manifest,n=re.subn(r'(?m)^'+key+r': [^\r\n]*',key+': '+value,manifest)
        assert n==1
    changes={mf:manifest.encode(),'classes.dex':(overlay/'merged.dex').read_bytes()}
    row='app.zipper.knot\tKnot\t送信取消の赤色表示と自分の取消メッセージの非表示'
    changes[cat]=('\n'.join(sorted(z.read(cat).decode().splitlines()+[row]))+'\n').encode()
    added={ext:(overlay/'code/classes.dex').read_bytes()}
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
            for f in sorted((overlay/'patches').rglob('*.class')):
                added[f.relative_to(overlay/'patches').as_posix()]=f.read_bytes()
            for name,body in added.items():
                from zipfile import ZipInfo,ZIP_DEFLATED
                zi=ZipInfo(name, datetime.fromisoformat(stamp).timetuple()[:6])
                w.writestr(zi,body,compress_type=ZIP_DEFLATED,compresslevel=9)
    emit()
    assert not set(added).intersection(z.namelist())
    def read_catalog():
        return subprocess.check_output(['java','-Xmx240m','-cp',classpath,'BundleCatalog',str(target)])
    assert changes[cat]==read_catalog()
    # Android exposes the six existing Yahoo! Weather providers in the DEX only.
    android_only=Path(__file__).with_name('android-only.tsv').read_text().splitlines()
    assert all(line.split('\t')[-1].encode() in changes['classes.dex'] for line in android_only)
    android=changes[cat].decode().splitlines()+android_only
    assert len(set(android))==len(android) and row.split('\t')[-1].encode() in changes['classes.dex']
    target.with_name('manager-android-catalog.tsv').write_text('\n'.join(sorted(android))+'\n')
    with ZipFile(target) as w:
        assert w.namelist()==z.namelist()+list(added) and w.testzip() is None
        assert set(changes)=={n for n in z.namelist() if w.read(n)!=z.read(n)}
        print("Untouched ZIP entries",len(z.namelist())-len(changes))
        assert len(changes)==3 and b"Lapp/zipper/knot/RecallOptions;" in w.read(ext)
print(hashlib.sha256(target.read_bytes()).hexdigest(),target)
