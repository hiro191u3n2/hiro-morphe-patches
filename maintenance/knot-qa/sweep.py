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
changed=[1,4,9,15,17,19]
combos=[c for n in range(2,len(changed)+1) for c in itertools.combinations(changed,n)]
combos.append(tuple([8]+changed))
combos.extend([(1,9),(1,15),(1,19),(9,11,15),(9,12,15,19),(1,8,9,11,13,15,16,17,18,19),(4,19,20),(1,4,6,16,19,20)])
combos=list(dict.fromkeys(combos))
test('app.zipper.knot','original.apk',list(range(grid+1,21,4))+combos[grid::4])
apps=['org.fossify.calendar','org.fossify.gallery','io.github.jd1378.otphelper','com.aurora.store']
fixtures=["https://github.com/FossifyOrg/Calendar/releases/download/1.12.2/calendar-25-foss-release.apk","2825816d0a972bd85eb289e556221293fadecfd3179a4a2531bde6f89c6f0238","https://github.com/FossifyOrg/Gallery/releases/download/1.14.3/gallery-52-foss-arm64-v8a-release.apk","9fd3e3ba6843825728872cc9e7ca236450fb207c69fe7423b7aeb83dca42da67","https://github.com/jd1378/otphelper/releases/download/v1.20.7/otp-helper--release-1.20.7--universal-55000-signed.apk","456c11810f4134fbacb00514836701b5dced8dc32e19dc87220884ef592b06f0","https://f-droid.org/repo/com.aurora.store_76.apk","fd9c75d90d0f4a7c132b9b4a5a2cf1992a45e03b8d8ff988b7dcfbc0db2c4d11"]
call('curl','--retry','3','--retry-all-errors','-fsSL',fixtures[2*grid],'-o','fixture.apk')
assert hashlib.sha256(Path('fixture.apk').read_bytes()).hexdigest()==fixtures[2*grid+1]
test(apps[grid],'fixture.apk',range(3 if grid<2 else 2))
