from zipfile import ZipFile
import sys
from loguru import logger
logger.remove()
from androguard.core.dex import DEX
from collections import Counter
ks='Lapp/zipper/knot/'
def dex(z):
 for f in z.namelist():
  if f.startswith('classes') and f.endswith('.dex'):
   yield DEX(z.read(f))
def inspect(apk,modern):
 with ZipFile(apk) as z:
  classes=[c for d in dex(z) for c in d.get_classes() if c.get_name().startswith(ks)]
  assert len({c.get_name() for c in classes})==len(classes)
  fields={f'{c.get_name()}->{f.get_name()} {f.get_descriptor()}' for c in classes for f in c.get_fields()}
  tables={}
  checks=set()
  for c in classes:
   for m in c.get_methods():
    if not m.get_code(): continue
    if c.get_name() in [ks+'VerifiedTable;',ks+'VerifiedTable33;'] and m.get_name()=='create':
     ops=[(i.get_name(),i.get_output()) for i in m.get_instructions()]
     tables[c.get_name()]=ops
     for op,arg in ops:
      if op.startswith(('iput','iget')):
       target=arg.split(', ')[-1]
       assert target in fields,target
    if m.get_name()=='load' and c.get_name()==ks+'mapping/Mappings;':
     ops=[(i.get_name(),i.get_output()) for i in m.get_instructions()]
     assert 'ColdStartHost;->direct' in ops[0][1] and 'MappingCache;' in ops[4][1]
     checks.add("Mappings")
    if m.get_name()=='build' and c.get_name()==ks+'utils/ModuleResources;':
     ops=[i.get_output() for i in m.get_instructions()]
     assert sum('LocaleSource;->info(' in op for op in ops)==1
     assert ('Landroid/content/Context;' in m.get_descriptor()) == modern
     checks.add("Locale")
  assert len(checks)==2, checks
  a=tables[ks+'VerifiedTable;']; b=tables[ks+'VerifiedTable33;']
  if modern:
   assert len(a)==3 and 'VerifiedTable33;->create()' in a[0][1] and len(b)>1300 and any('->callIncoming ' in arg for _,arg in b)
  else:
   assert len(a)==1308 and len(b)==2 and not any('->callIncoming ' in arg for _,arg in a)
  print(apk, 'old and new table instruction counts:',len(a),len(b), 'all references resolved')
for k,apk in enumerate(sys.argv[1:]):
 inspect(apk,k==1)
