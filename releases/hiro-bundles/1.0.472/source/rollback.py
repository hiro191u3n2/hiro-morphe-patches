"""Reissue the exact 1.0.469 payload as 1.0.472 for the Manager update channels."""
from pathlib import Path
from zipfile import ZipFile
import sys,hashlib,re,copy
base,target=map(Path,sys.argv[1:3])
stamp=sys.argv[3]
assert hashlib.sha256(base.read_bytes()).hexdigest()=='838da673d6967c96b5963e33a3ffba60d19195fc0a19b653847b28d42ee8fc23'
assert not target.exists()
mf='META-INF/MANIFEST.MF'
with ZipFile(base) as z:
    assert len(z.namelist())==len(set(z.namelist()))==542
    manifest=z.read(mf).decode()
    for key,value in [('Description','Restore Hiro v1.0.469 patch payload.'),('Version','1.0.472'),('Timestamp',stamp)]:
        manifest,n=re.subn(r'(?m)^'+key+r': [^\r\n]*',key+': '+value,manifest)
        assert n==1
    replacements={mf:manifest.encode()}
    with ZipFile(target,'w',compresslevel=9) as w:
        # Preserve the compressed payload of every unchanged entry including large assets.
        items=z.infolist()
        ends=[i.header_offset for i in items[1:]]+[z.start_dir]
        for i,end in zip(items,ends):
            clone=copy.copy(i)
            if i.filename in replacements:
                w.writestr(clone,replacements[i.filename],compresslevel=9)
                continue
            assert end>i.header_offset
            z.fp.seek(i.header_offset)
            clone.header_offset=w.fp.tell()
            data=z.fp.read(end-i.header_offset)
            assert data[:4]==b'PK\x03\x04' and len(data)==end-i.header_offset
            w.fp.write(data)
            w.filelist.append(clone)
            w.NameToInfo[i.filename]=clone
            w.start_dir=w.fp.tell()
            w._didModify=True
    with ZipFile(target) as w:
        assert w.namelist()==z.namelist() and w.testzip() is None
        assert set(replacements)=={n for n in z.namelist() if w.read(n)!=z.read(n)}
print(hashlib.sha256(target.read_bytes()).hexdigest(),target)
