from pathlib import Path as P
import copy, datetime, hashlib, re, zipfile
stamp=P('stamp').read_text().strip()
version=P('version').read_text().strip()
assert version=='1.0.616'
mpp=P('Hiro_Morphe_Patches_v'+version+'.mpp')
catalog='META-INF/hiro-publication/manager-catalog.tsv'
head='META-INF/MANIFEST.MF'
runtime='extensions/knot_pure_black.mpe'
row='app.zipper.knot\tKnot\t'+P('name').read_text().strip()
android=P('base-android.tsv').read_bytes()
with zipfile.ZipFile('old.mpp') as old,zipfile.ZipFile(mpp,'w') as new:
    base=old.read(catalog).decode().splitlines()
    assert set(base)<=set(android.decode().splitlines())
    assert base.count(row)==android.decode().splitlines().count(row)==1
    header=old.read(head).decode()
    assert 'Version: 1.0.615\r\n' in header
    for key,value in [('Version',version),('Timestamp',stamp),('Description','Knot 3.4.0-beta4: keep the LINE chat status bar pure black.')]:
        header,n=re.subn('(?m)^'+key+': [^\r\n]+',key+': '+value,header)
        assert n==1
    updates={runtime:P('runtimeDex/classes.dex').read_bytes(),head:header.encode()}
    assert old.read(runtime)!=updates[runtime] and updates[runtime].startswith(b'dex\n')
    new.comment=old.comment
    for orig in sorted(old.infolist(),key=lambda i:i.header_offset):
        out=copy.copy(orig)
        if orig.filename in updates:
            out.date_time=datetime.datetime.fromisoformat(stamp).timetuple()[:6]
            new.writestr(out,updates[orig.filename],compresslevel=9)
        else:
            old.fp.seek(orig.header_offset)
            out.header_offset=new.fp.tell()
            new.fp.write(old.fp.read(orig._end_offset-orig.header_offset))
            new.start_dir=new.fp.tell()
            new.filelist.append(out)
            new.NameToInfo[out.filename]=out
with zipfile.ZipFile('old.mpp') as old,zipfile.ZipFile(mpp) as new:
    assert new.namelist()==old.namelist() and len(new.namelist())==len(set(new.namelist())) and new.testzip() is None
    assert {k for k in new.namelist() if new.read(k)!=old.read(k)}==set(updates)
    for k,v in updates.items(): assert new.read(k)==v
    print('Changed only:',sorted(updates),'preserved:',len(new.namelist())-len(updates))
    print(hashlib.sha256(mpp.read_bytes()).hexdigest(),mpp.stat().st_size)
P('outgoing').mkdir(exist_ok=True)
P('outgoing/manager-android-catalog.tsv').write_bytes(android)
P('outgoing/manager-changes.tsv').write_text('updated\tapp.zipper.knot\t'+P('name').read_text().strip()+'\n')
