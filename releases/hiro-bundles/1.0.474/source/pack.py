"""Assemble the 1.0.474 bundle from the 1.0.473 release and the generated overlay."""
from pathlib import Path
from zipfile import ZipFile
import sys,hashlib,re,copy
base,overlay,target=map(Path,sys.argv[1:4])
stamp=sys.argv[4]
assert hashlib.sha256(base.read_bytes()).hexdigest()=='4b17d35ccd072ac326e659d7d39cc4515814c2638b73201dc16432cb95552be6'
required={'classes.dex','app/hiro/berrybfcache/patches/BfCacheRepairPatch.class',
          'app/hiro/berryqueue/patches/BerryMessageQueuePatch$3.class'}
replacements={f.relative_to(overlay).as_posix():f.read_bytes() for f in overlay.rglob('*') if f.is_file()}
assert set(replacements)==required
mf='META-INF/MANIFEST.MF'
with ZipFile(base) as z:
    # Update only the description in the JVM provider. Keep its original ABI.
    queue='app/hiro/berryqueue/patches/BerryMessageQueuePatch.class'
    data=z.read(queue)
    import struct
    def utf(s):
        raw=s.encode('utf-8')
        return b'\x01'+struct.pack('>H',len(raw))+raw
    old='Berry 3.84.37では起動の互換性を優先して対象SDKと権限を元のまま維持し、ロックフリーMessageQueueを強制しません。その他の版では対象SDKを37以上に設定し、Android 17以降でLAN権限を初回のみ要求します。'
    new='Android 17のロックフリーMessageQueueを使うため、対象SDKを37以上に設定します。3.84.37では起動時の復旧処理を維持し、LAN権限を追加しません。ルーターなどに接続できない場合や起動時に固まる場合は、この項目をオフにして未改造のAPKに再適用してください。他の対応版は従来どおりです。'
    assert data.count(utf(old))==1
    replacements[queue]=data.replace(utf(old),utf(new))
    manifest=z.read(mf).decode()
    for key,value in [('Description','Berry Browser 3.84.37 MessageQueue switch.'),('Version','1.0.474'),('Timestamp',stamp)]:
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
