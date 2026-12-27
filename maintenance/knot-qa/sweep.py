import csv,zipfile,sys,subprocess,json,hashlib,os
from pathlib import Path
def call(*args, **kw):
 return subprocess.run(list(map(str,args)),check=True,**kw)
grid=int(sys.argv[1])-1
p=next(Path('.').glob('Hiro_Morphe_Patches_v*.mpp'))
print('TEST SHA',hashlib.sha256(p.read_bytes()).hexdigest(),flush=True)
def links(file):
 return call('java','-cp','bin:morphe.jar:android.jar','LinkTest','original.apk',file,capture_output=True,text=True).stdout.splitlines()[1:]
def identity(path):
 import re
 tool=Path(os.environ["ANDROID_HOME"])/"build-tools/37.0.0/aapt2"
 text=call(str(tool),'dump','badging',path,capture_output=True,text=True).stdout
 return re.search(r"^package: name='([^']+)'",text,re.M).group(1)
def test(pkg,apk,indices):
 assert identity(apk)==pkg
 opts=list(dict.fromkeys(row[2] for row in csv.reader(open('base.tsv'),delimiter='\t') if row[0]==pkg))
 assert opts
 for num in indices:
  names=opts if num==0 else [opts[i-1] for i in num] if isinstance(num,tuple) else [opts[num-1]]
  flags=['--exclusive']+sum((['-e',n] for n in names),[]) if num!=0 else []
  prefix=pkg+'-'+str(num).replace(' ','')
  dest=prefix+'.apk'
  with open(prefix+'.log','w') as log:
   try:call('java','-jar','morphe.jar','patch','--validate','--unsigned','--save-original=OFF','-p',p,*flags,'-o',dest,'-r',prefix+'.json',apk,stdout=log,stderr=subprocess.STDOUT)
   except Exception:
    print(Path(prefix+'.log').read_text()[-1600:]);raise
  report=json.loads(Path(prefix+'.json').read_bytes())
  assert identity(dest)==pkg,(pkg,num)
  assert report['success'] and not report['failedPatches'] and sorted(names)==sorted(report['appliedPatches']),names
  with zipfile.ZipFile(apk) as original,zipfile.ZipFile(dest) as out:
   assert out.testzip()==None and len(set(out.namelist()))==len(out.namelist())
   diffs=[k for k in out.namelist() if k not in original.namelist() or out.getinfo(k).CRC!=original.getinfo(k).CRC]
   assert any(k.endswith('.dex') or k=='AndroidManifest.xml' or k.startswith('res/') for k in diffs)
  if apk=='original.apk':
   assert links(dest)==baseline
  Path(dest).unlink()
  print('VERIFIED',pkg,num,names,flush=True)
baseline=links('original.apk')
print('ORIGINAL unresolved',baseline[:3])
import itertools
changed=[1,9,15,16,17,18]
combos=[c for n in range(2,len(changed)+1) for c in itertools.combinations(changed,n)]
combos.append(tuple([8]+changed))
combos.extend([(1,9),(1,15),(1,19),(9,11,15),(9,12,15,19),(1,8,9,11,13,15,16,17,18,19),(4,19,20),(1,4,6,16,19,20)])
combos=list(dict.fromkeys(combos))
test('app.zipper.knot','original.apk',list(range(grid+1,21,4))+combos[grid::4])
