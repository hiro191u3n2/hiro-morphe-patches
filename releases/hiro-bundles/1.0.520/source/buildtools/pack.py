from pathlib import Path
from zipfile import ZipFile
import sys,hashlib,re,copy,subprocess
base,overlay,target=map(Path,sys.argv[1:4])
version,stamp,classpath=sys.argv[4:7]
mf='META-INF/MANIFEST.MF'
cat='META-INF/hiro-publication/manager-catalog.tsv'
ext='extensions/hiro_tiktok4813_comment_gap.mpe'
with ZipFile(base) as z:
    assert ext not in z.namelist()
    manifest=z.read(mf).decode()
    for key,value in [('Description','TikTok 48.1.3 comment input spacing.'),('Version',version),('Timestamp',stamp)]:
        manifest,n=re.subn(r'(?m)^'+key+r': [^\r\n]*',key+': '+value,manifest)
        assert n==1
    changes={mf:manifest.encode(),'classes.dex':(overlay/'merged.dex').read_bytes()}
    row='com.zhiliaoapp.musically\tTikTok\tコメント入力欄の下の余白を修正（TikTok 48.1.3）'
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
                zi=ZipInfo(name, (2026,12,15,0,0,0))
                w.writestr(zi,body,compress_type=ZIP_DEFLATED,compresslevel=9)
    emit()
    def read_catalog():
        return subprocess.check_output(['java','-Xmx240m','-cp',classpath,'BundleCatalog',str(target)])
    assert changes[cat]==read_catalog()
    with ZipFile(target) as w:
        assert w.namelist()==z.namelist()+list(added) and w.testzip() is None
        assert set(changes)=={n for n in z.namelist() if w.read(n)!=z.read(n)}
        print("Untouched ZIP entries",len(z.namelist())-len(changes))
        assert len(changes)==3 and b"CommentGap;" in w.read(ext)
print(hashlib.sha256(target.read_bytes()).hexdigest(),target)
