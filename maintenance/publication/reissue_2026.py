import copy, datetime, hashlib, json, os, shutil, zipfile, re, subprocess, base64
from pathlib import Path

def sha(p):
    with open(p, 'rb') as f:
        return hashlib.file_digest(f,'sha256').hexdigest()

base = '2.0.24'
new = '2.0.26'
stamp = '2026-12-28T15:51:00'
assert sha('base.mpp') == '4f91a209bfbb6b68d8f8ff5b131fb5fc03c6aa273ca261cde9ec6e08ed99b898'
mf = 'META-INF/MANIFEST.MF'
with zipfile.ZipFile('base.mpp') as a:
    old = a.read(mf).decode()
    assert 'Version: '+base in old.splitlines() and 'Name: Hiro SwiftKey Patches' in old.splitlines()
    data = old.replace('Version: '+base, 'Version: '+new)
    data,n = re.subn(r'(?m)^Timestamp: [^\r\n]+', 'Timestamp: '+stamp, data)
    assert n == 1
    items = sorted(a.infolist(), key=lambda i:i.header_offset)
    offsets = [x.header_offset for x in items] + [a.start_dir]
    assert len(set(a.namelist())) == len(items)
    with zipfile.ZipFile('new.mpp', 'x') as out:
        for i,src in enumerate(items):
            item = copy.copy(src)
            if src.filename == mf:
                item.date_time = datetime.datetime.fromisoformat(stamp).timetuple()[:6]
                out.writestr(item, data.encode(), compresslevel=6)
                continue
            item.header_offset = out.fp.tell()
            a.fp.seek(offsets[i])
            count = offsets[i+1] - offsets[i]
            while count:
                chunk = a.fp.read(min(count, 1024*1024))
                assert chunk
                out.fp.write(chunk)
                count -= len(chunk)
            out.start_dir = out.fp.tell()
            out.filelist.append(item)
            out.NameToInfo[item.filename] = item
    with zipfile.ZipFile('new.mpp') as b:
        assert b.namelist() == a.namelist()
        assert b.read(mf) == data.encode()
        for name in a.namelist():
            if name == mf: continue
            with a.open(name) as x, b.open(name) as y:
                assert hashlib.file_digest(x, 'sha256').digest() == hashlib.file_digest(y, 'sha256').digest()
        print('Verified',len(items)-1,'unchanged entries and one new manifest',data)
        print('Manifest offsets',a.getinfo(mf).header_offset,b.getinfo(mf).header_offset,a.start_dir,b.start_dir)
receipt = dict(version=new,base=base,base_sha256=sha('base.mpp'),sha256=sha('new.mpp'),upload_bytes=Path('new.mpp').stat().st_size)
print('CANDIDATE',json.dumps(receipt))
subprocess.run(['zstd','-4','--long=30','--patch-from=base.mpp','new.mpp','-o','delta.zst'],check=True)
subprocess.run(['zstd','-d','--long=30','--patch-from=base.mpp','delta.zst','-o','restored.mpp'],check=True)
assert sha('restored.mpp') == receipt['sha256']
receipt['delta_sha256'] = sha('delta.zst')
print('VERIFIED', json.dumps(receipt))
# Compact transport for the public release delta, never the full MPP.
blob = subprocess.check_output(['zstd','-q','-7','-c','delta.zst'])
print('Delta and transport sizes', Path('delta.zst').stat().st_size, len(blob))
if len(blob) <= 150000:
    for i in range(0,len(blob),900):
        print('DELTA',i,base64.b64encode(blob[i:i+900]).decode())
