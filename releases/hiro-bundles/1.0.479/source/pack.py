"""Assemble the 1.0.479 bundle from the 1.0.478 release and the generated overlay."""
from pathlib import Path
from zipfile import ZipFile
import sys,hashlib,re,copy
base,overlay,target=map(Path,sys.argv[1:4])
stamp=sys.argv[4]
assert hashlib.sha256(base.read_bytes()).hexdigest()=='224a92cb7d2fcd7021d5a18f4177fe662a96a934c85a2809df7906ab756f06bc'
required={'META-INF/hiro-berry-instagram/source/InstagramPostLinks.java','extensions/berry_instagram_post_links.mpe','classes.dex','app/hiro/berry/patches/ForegroundTabsPatch.class'}
replacements={f.relative_to(overlay).as_posix():f.read_bytes() for f in overlay.rglob('*') if f.is_file()}
assert set(replacements)==required
mf='META-INF/MANIFEST.MF'
with ZipFile(base) as z:
    manifest=z.read(mf).decode()
    for key,value in [('Description','Berry Browser 3.84.37 link routing and app handoff.'),('Version','1.0.479'),('Timestamp',stamp)]:
        manifest,n=re.subn(r'(?m)^'+key+r': [^\r\n]*',key+': '+value,manifest)
        assert n==1
    replacements[mf]=manifest.encode()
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
