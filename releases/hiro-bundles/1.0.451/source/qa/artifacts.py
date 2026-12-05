from pathlib import Path
from zipfile import ZipFile
import subprocess as sp, os, re, hashlib
b=Path('build'); final=b/'patched.apk'; old=max(b.glob('tmp/*/merge/*-merged.apk'),key=lambda p:p.stat().st_mtime)
aapt=os.environ['AAPT']
def text(cmd):return sp.check_output(cmd,text=True)
def resources(apk):return dict(re.findall(r'^    resource (0x[0-9a-f]+) (\S+)',text([aapt,'dump','resources',apk]),re.M))
a=resources(old);v=resources(final);assert a.items() <= v.items()
with ZipFile(old) as o,ZipFile(final) as n:
 for key in o.namelist():
  if key.startswith('assets/dexopt/baseline.'): assert len(n.read(key))>0; continue
  if key=='res/xml/preferences.xml': continue
  if key.startswith(('assets/','res/','lib/')): assert n.read(key)==o.read(key),key
def manifest(apk):return text([aapt,'dump','xmltree','--file','AndroidManifest.xml',apk])
def preference_tree(apk, remove_default=False):
 lines=text([aapt,'dump','xmltree','--file','res/xml/preferences.xml',apk]).splitlines()
 out=[]; inside=False; removed=0
 for line in lines:
  line=re.sub(r' \(line=\d+\)', '', line)
  if line.lstrip().startswith('E: '):
   inside=False
  if 'android:key(' in line:
   inside='="keep_widget_updated"' in line
  if remove_default and inside and 'android:defaultValue(' in line:
   assert line.endswith('=false')
   removed+=1
   continue
  out.append(line)
 if remove_default: assert removed==1
 return out
assert preference_tree(old,True)==preference_tree(final)
x=manifest(old);y=manifest(final)
def items(t,tag):return re.findall('E: '+tag+r' \(line=.*?\n(?:.*?\n)*?[^\n]*:name\(0x01010003\)="([^"]+)"',t)
assert set(items(x,'uses-permission'))==set(items(y,'uses-permission'))
assert set(items(x,'receiver')) <= set(items(y,'receiver'))
assert set(items(y,'receiver'))-set(items(x,'receiver'))=={'app.hiro.volumeace.AmberWidget'}
assert 'android.permission.INTERNET' not in text([aapt,'dump','permissions',final])
assert 'android.permission.FOREGROUND_SERVICE' in text([aapt,'dump','permissions',final])
with ZipFile(b/'runtime.jar') as extension:
 assert not any(name.startswith('it/braincrash/volumeace/') for name in extension.namelist()), 'Compile-only host API included'
with ZipFile(os.environ['BASE_MPP']) as before,ZipFile(os.environ['MPP']) as after:
 exempt={'classes.dex','META-INF/MANIFEST.MF','extensions/volume_ace_res.zip','extensions/volume_ace.mpe','app/hiro/volumeace/patches/VolumeAcePatch.class'}
 assert set(after.namelist()) == set(before.namelist())
 assert all(before.read(name)==after.read(name) for name in before.namelist() if name not in exempt)
 manifest_lines=after.read('META-INF/MANIFEST.MF').decode().splitlines()
 assert 'Version: '+os.environ['VERSION'] in manifest_lines
 assert len(set(after.namelist()))==len(after.namelist())
 catalog=text(['java','-Xmx160m','-XX:+UseSerialGC','-cp',os.environ['TOOLS']+'/morphe.jar',os.environ.get('CATALOG_TOOL','maintenance/publication/BundleCatalog.java'),os.environ['MPP']])
 assert catalog.encode()==after.read('META-INF/hiro-publication/manager-catalog.tsv')
print(text(['java','-Xmx160m','-XX:+UseSerialGC','-cp',os.environ['TOOLS']+'/morphe.jar','qa/InspectApk.java',old,final]).strip())
print('Original resource names/IDs preserved:',len(a),'; new:',len(v)-len(a),'Full split merge, existing resource files, original receivers/permissions and catalog verified.')

print(text(['java','-Xmx288m','-cp',os.environ['TOOLS']+'/morphe.jar','qa/CheckBundleDex.java',os.environ['BASE_MPP'],os.environ['MPP']]).strip())
