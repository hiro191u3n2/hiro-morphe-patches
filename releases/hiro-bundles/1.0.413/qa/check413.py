from zipfile import ZipFile
from androguard.core.dex import DEX
from loguru import logger
from pathlib import Path
import json
logger.remove()
for n in ['only','patched']:
 with ZipFile('next/'+n+'.apk') as a:
  methods={}
  for file in a.namelist():
   if file.startswith('classes') and file.endswith('.dex'):
    d=DEX(a.read(file))
    for cls in d.get_classes():
     if cls.get_name().startswith('Lapp/zipper/knot/'):
      for method in cls.get_methods():
       if method.get_name() in ('get','hook','initializeModule','<init>','label','description') and method.get_code():
        methods[cls.get_name()[17:-1],method.get_name(),method.get_descriptor().replace(' ','')]=list(method.get_instructions())
  def pick(cls,method):
   return [m for (c,k,desc),m in methods.items() if c.endswith(cls) and k==method and (method!='get' or desc=='(I)Ljava/lang/String;')][0]
  def jump(code,idx,expected):
   addr=sum(x.get_length() for x in code[:idx]); target=addr+code[idx].get_ref_off()*2
   assert target==sum(x.get_length() for x in code[:expected]),(idx,target,expected)
  m=pick('utils/ModuleResources','get');assert [x.get_name() for x in m[:5]]==['if-gez','invoke-static','move-result-object','if-eqz','return-object'];jump(m,0,5);jump(m,3,5)
  assert '->resources()' in m[5].get_output()
  move=pick('hooks/KeywordAssistInSearchBarHook','hook');jump(move,2,4);assert '->keywordAssistInSearchBar' in move[4].get_output()
  for cls,method,marker in [('KnotConfig','<init>','->register('),('Main','initializeModule','->install(')]:
   m=pick(cls,method)
   assert sum('RoomOptions;'+marker in x.get_output() for x in m)==1
   assert sum('TalkSearchOption;'+marker in x.get_output() for x in m)==(n=='patched')
  print(n,'verified registration, setting lookup, startup, and branch targets')
prev=ZipFile('next/base412.mpp'); now=ZipFile('Hiro_Morphe_Patches_v1.0.413.mpp')
changed={n for n in prev.namelist() if prev.read(n)!=now.read(n)}
assert changed=={'META-INF/MANIFEST.MF','META-INF/hiro-publication/manager-catalog.tsv','classes.dex'}
assert set(now.namelist())-set(prev.namelist())=={'app/hiro/knot/patches/RoomControlsPatch.class','extensions/knot_room_controls.mpe'}
print('all previous JVM providers and extensions byte-identical')
