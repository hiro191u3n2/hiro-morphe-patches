"""Verify merged DEX, the exact option allowlist and all rebuilt output paths."""
from loguru import logger
logger.remove()
from androguard.core.dex import DEX
from zipfile import ZipFile
from pathlib import Path
import re, sys, hashlib, zlib, struct, json
mpp,dst=map(Path,sys.argv[1:])
def literal(ins):
    return ins.get_output().split(', ',1)[1].strip('"')
def strings(cls, register=False):
    return {literal(i) for m in cls.get_methods() if not register or m.get_name() in ('register','<clinit>') for i in m.get_instructions() if i.get_name().startswith('const-string')}
def dex(blob):
    assert hashlib.sha1(blob[32:]).digest()==blob[12:32]
    assert zlib.adler32(blob[12:])==struct.unpack('<I',blob[8:12])[0]
    return DEX(blob)
badge='Lapp/zipper/knot/ui/settings/HiroBadge;'
page='Lapp/zipper/knot/ui/settings/SettingsPage;'
with ZipFile(mpp) as z:
    d=dex(z.read('classes.dex'))
    ext={k:dex(z.read(k)) for k in z.namelist() if k.startswith('extensions/knot_') and k.endswith('.mpe')}
    assert len(ext)==14
    included=ext['extensions/knot_hiro_badge.mpe'].get_class(badge)
    defined={s for s in strings(included) if s.startswith('hiro_') and len(s)>5}
    assert len(defined)==20 and 'hiro' in strings(included) and 'ji hiro' not in strings(included)
    rows={line.split('\t')[2] for line in z.read('META-INF/hiro-publication/manager-catalog.tsv').decode().splitlines() if line.startswith('app.zipper.knot\t')}
    names=set()
    affected=set()
    keys=set()
    for c in d.get_classes():
        if not c.get_name().startswith('Lapp/hiro/knot/patches/') or not c.get_name().endswith('Patch;'):continue
        values=strings(c)
        assert {'3.3.0','3.2.0','app.zipper.knot'}<=values and len(rows&values)==1
        name,=values&rows
        names.add(name)
        path,=[s[1:] for s in values if s[1:] in ext]
        registered={s for cl in ext[path].get_classes() if any(m.get_name()=='register' for m in cl.get_methods()) for s in strings(cl,True) if s.startswith('hiro_') and len(s)>5}
        assert not keys&registered
        keys.update(registered)
        uses=any('BadgeSupport;->SHARED' in i.get_output() for m in c.get_methods() for i in m.get_instructions())
        assert uses==bool(registered),name
        if uses:affected.add(name)
    assert len(affected)==10 and names==rows and len(names)==13
    assert keys==defined,(keys-defined,defined-keys)
    print("PASS 20 registered keys match the badge, 10/13 Android providers use it",flush=True)
processed=0
for path in sorted(dst.glob('*.apk')):
    report=json.loads(path.with_suffix('.json').read_text())
    selected=bool(affected.intersection(report['appliedPatches']))
    with ZipFile(path) as z:
        found=0
        hooks=[]
        for k in z.namelist():
            if not re.fullmatch(r'classes\d*\.dex',k):continue
            blob=z.read(k)
            if badge.encode() not in blob and page.encode() not in blob:continue
            d=dex(blob)
            if d.get_class(badge):found+=1
            c=d.get_class(page)
            if not c:continue
            for m in c.get_methods():
                for i in m.get_instructions():
                    if badge+'->bind(' in i.get_output():
                        hooks.append(m.get_name())
        assert found==int(selected) and sorted(hooks)==(['addPickerRow','addToggleRow'] if selected else []),(path,found,hooks)
    processed+=1
assert processed>=20
print('PASS badge hooks in',processed,'outputs')
