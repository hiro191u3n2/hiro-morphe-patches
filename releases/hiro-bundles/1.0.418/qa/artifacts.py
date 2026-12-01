from pathlib import Path
from zipfile import ZipFile
from loguru import logger
from androguard.core.dex import DEX
import json
logger.remove()
prefix='Lapp/zipper/knot/'
def inventory(z):
    methods={}; classes=set()
    for f in z.namelist():
        if not(f.startswith('classes') and f.endswith('.dex')):continue
        for c in DEX(z.read(f)).get_classes():
            cls=c.get_name();assert cls not in classes;classes.add(cls)
            if cls.startswith(prefix):
                for m in c.get_methods():
                    methods[cls,m.get_name(),m.get_descriptor().replace(' ','')]=list(m.get_instructions()) if m.get_code() else []
    return classes,methods
with ZipFile('Knot.apk') as original:
    base,m0=inventory(original)
    resources={n:original.read(n) for n in original.namelist() if n.startswith(('res/','assets/','lib/')) or n in ['AndroidManifest.xml','resources.arsc']}
for mode in ('solo','all'):
    result=json.loads(Path('build/'+mode+'.json').read_text())
    assert result['success'] and not result['failedPatches'] and len(result['appliedPatches'])==(1 if mode=='solo' else 5)
    with ZipFile('build/'+mode+'.apk') as z:
        assert all(z.read(n)==b for n,b in resources.items())
        cls,m=inventory(z)
        assert base.issubset(cls) and set(m0).issubset(m)
        def method(c,name):return next(v for (t,n,d),v in m.items() if t==prefix+c+';' and n==name)
        def refs(code):return [i.get_output() for i in code]
        for c,n in [('hooks/ReadReceiptHandler','recordReadEvent'),('ui/MessageReadSheet','readStoredReaders'),('ui/ReadHistoryViewer','clearChatHistory'),('ui/ReadHistoryViewer','loadEntries')]:
            assert sum('ReceiptRetention;->read()' in s for s in refs(method(c,n)))==1
        init=refs(method('Main','initializeModule'))
        for feature in ['ReceiptTap','FixedTalkOrderOption','TalkSearchOption','RoomOptions','CallRingOption']:
            assert sum(feature+';->install(' in s for s in init)==(1 if mode=='all' or feature=='ReceiptTap' else 0)
        handler=method('hooks/ReadReceiptHandler','lambda$hookThriftReadReceipt$0$app-zipper-knot-hooks-ReadReceiptHandler')
        code=refs(handler)
        assert sum('ReceiptTap;->sent(' in s for s in code)==2
        for j in range(len(code)):
            if 'ReceiptTap;->sent(' in code[j]:
                assert 'Chain;->proceed()' in code[j-2] and handler[j-1].get_name()=='move-result-object'
            if 'Chain;->proceed([Ljava/lang/Object;)' in code[j]:
                assert handler[j+2].get_name()=='return-object'
        assert any('ReceiptTap;->clear(' in s for s in refs(method('ui/ReadHistoryViewer','clearChatHistory')))
        for n in ['childMessageIds','itemViewOf']:assert method('hooks/UnsendProtector',n)
        for n in ['ReceiptTap','IncomingReceipts','ReceiptRetention','ReceiptRowFields']:assert prefix+n+';' in cls
        # Resolve injected static Kotlin/Knot references to their actual APK methods.
        import re
        for (c,n,d),ins in m.items():
            if c not in (prefix+'ReceiptTap;',prefix+'ReceiptRetention;'):continue
            for i in ins:
                for ref in re.finditer(r'(Lapp/zipper/knot/[^;]+;)->([\w$<>]+)(\([^)]*\)[^ ,]+)',i.get_output().replace(' ','')):
                    owner,name,desc=ref.groups()
                    assert (owner,name,desc) in m,(owner,name,desc)
with ZipFile('base.mpp') as prev,ZipFile('build/Hiro_Morphe_Patches_v1.0.418.mpp') as cur:
    assert cur.testzip() is None
    assert set(cur.namelist())-set(prev.namelist())=={'extensions/knot_read_time.mpe','app/hiro/knot/patches/ReadTimePatch.class'}
    assert set(prev.namelist())-set(cur.namelist())==set()
    assert {n for n in prev.namelist() if prev.read(n)!=cur.read(n)}=={'classes.dex','META-INF/MANIFEST.MF','META-INF/hiro-publication/manager-catalog.tsv'}
print('MPP delta, stock APK classes/resources, five-patch coexistence, retention call sites, successful RPC and skipped RPC branches verified')
