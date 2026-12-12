"""Assemble the 1.0.470 bundle from the 1.0.469 release and the generated overlay."""
from pathlib import Path
from zipfile import ZipFile
import sys,hashlib,re,copy
base,overlay,target=map(Path,sys.argv[1:4])
stamp=sys.argv[4]
assert hashlib.sha256(base.read_bytes()).hexdigest()=='838da673d6967c96b5963e33a3ffba60d19195fc0a19b653847b28d42ee8fc23'
required={'app/hiro/berry/links/patches/InstagramPostLinkPatch.class','META-INF/hiro-berry-instagram/source/InstagramPostLinkPatch.java','classes.dex','app/hiro/berry/patches/ForegroundTabsPatch.class','app/hiro/berrybfcache/patches/BfCacheRepairPatch.class','extensions/berry_foreground_tabs.mpe','extensions/berry_messagequeue.mpe'}
replacements={f.relative_to(overlay).as_posix():f.read_bytes() for f in overlay.rglob('*') if f.is_file()}
assert set(replacements)==required
mf='META-INF/MANIFEST.MF'
with ZipFile(base) as z:
    # Update only the two UTF-8 constants in the JVM provider. Keep its original ABI.
    queue='app/hiro/berryqueue/patches/BerryMessageQueuePatch.class'
    data=z.read(queue)
    import struct
    def utf(s):
        raw=s.encode('utf-8')
        return b'\x01'+struct.pack('>H',len(raw))+raw
    for old,new in [('Berry queue diagnostics and local network permission','Berry local network permission'),
                    ('Android 17以降でOS標準のロックフリーMessageQueueを使用する対象SDK37以上へ設定。既に37以上なら維持。起動ログで実装を確認し、LAN権限を初回のみ要求。Android16以前への移植ではありません。実機での採用・高速化は未確認。',
                     'Android 17以降でOS標準のロックフリーMessageQueueを使用する対象SDK37以上へ設定。既に37以上なら維持。起動時のキュー診断は行わず、LAN権限を初回のみ要求。Android16以前への移植ではありません。実機での採用・高速化は未確認。')]:
        assert data.count(utf(old))==1
        data=data.replace(utf(old),utf(new))
    replacements[queue]=data
    manifest=z.read(mf).decode()
    for key,value in [('Description','Berry Browser startup and tab recovery.'),('Version','1.0.470'),('Timestamp',stamp)]:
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
