from pathlib import Path
from zipfile import ZipFile
from loguru import logger
from androguard.core.dex import DEX
import json, hashlib
logger.remove()
target='Lapp/zipper/knot/'
for apk in ['solo','all']:
    f=Path('build')/(apk+'.apk')
    result=json.loads(f.with_suffix('.json').read_text())
    assert result['success'] and len(result['appliedPatches'])==(4 if apk=='all' else 1)
    with ZipFile(f) as z:
        assert z.testzip() is None
        methods={};classes=set()
        for n in z.namelist():
            if not (n.startswith('classes') and n.endswith('.dex')): continue
            for c in DEX(z.read(n)).get_classes():
                name=c.get_name()
                if not name.startswith(target):continue
                assert name not in classes; classes.add(name)
                for m in c.get_methods():
                    methods[name,m.get_name(),m.get_descriptor().replace(' ','')]=list(m.get_instructions()) if m.get_code() else []
        assert (target+'utils/LineDBUtils;','getMyMid','()Ljava/lang/String;') in methods
        for cls,name,kind in [('KnotConfig','<init>','register'),('Main','initializeModule','install')]:
            instructions=next(v for (c,n,s),v in methods.items() if c==target+cls+';' and n==name)
            for opt in ['FixedTalkOrderOption','CallRingOption','RoomOptions','TalkSearchOption']:
                assert sum(opt+';->'+kind+'(' in i.get_output() for i in instructions)==(1 if apk=='all' or opt=='FixedTalkOrderOption' else 0)
        row=methods[target+'ui/settings/SettingsPage;','addItemRow','(Lapp/zipper/knot/KnotConfig$Item;)V']
        assert [i.get_name() for i in row[:5]]==['invoke-static','move-result-object','if-eqz','invoke-direct','return-void']
        assert 'FixedTalkOrderOption;->editorClick' in row[0].get_output() and 'SettingsPage;->addPickerRow' in row[3].get_output()
        assert row[5].get_name()=='iget-object' and '->key ' in row[5].get_output()
        assert sum(i.get_length() for i in row[2:5]) == 2*row[2].get_ref_off()
        for cls in ['TalkOrderEditor','TalkOrderRefresh','TalkOrder','FixedTalkOrderOption','TalkOrderBindings']:
            assert target+cls+';' in classes
        assert (target+'utils/LineDBUtils;','resolveMemberProfiles','(Ljava/util/Collection;)Ljava/util/Map;') in methods
        assert (target+'utils/LineTheme;','dialogTheme','(Landroid/content/Context;)I') in methods
        code=methods[target+'utils/ModuleResources;','get','(I)Ljava/lang/String;']
        addr=0; offset={}; end=[]
        for i in code:offset[addr]=i;end.append(addr);addr+=i.get_length()
        for p in range(0,15 if apk=='all' else 5,5):
            assert [i.get_name() for i in code[p:p+5]]==['if-gez','invoke-static','move-result-object','if-eqz','return-object']
            for j in [p,p+3]:assert end[j]+2*code[j].get_ref_off()==end[p+5]
        assert 'resources()' in code[15 if apk=='all' else 5].get_output()
with ZipFile('base.mpp') as old,ZipFile('build/Hiro_Morphe_Patches_v1.0.417.mpp') as cur:
    assert cur.testzip() is None
    assert len(cur.namelist())==len(set(cur.namelist())) and set(cur.namelist())==set(old.namelist())
    assert {n for n in old.namelist() if old.read(n)!=cur.read(n)}=={'classes.dex','META-INF/MANIFEST.MF','extensions/knot_fixed_talk_order.mpe','app/hiro/knot/patches/FixedTalkOrderPatch.class'}
    for n in ['classes.dex','extensions/knot_fixed_talk_order.mpe']:assert cur.read(n).startswith(b'dex\n')
print('original Knot APK, both patched APKs, all four option lookups, module entry points and aggregate archive verified')
