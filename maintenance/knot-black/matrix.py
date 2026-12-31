import json, hashlib, os, subprocess as sp, zipfile, shutil,sys
from pathlib import Path as P
from concurrent.futures import ThreadPoolExecutor
base=P("qa/matrix");base.mkdir(parents=True,exist_ok=True)
def sha(data):return hashlib.sha256(data).hexdigest()
bundle='Hiro_Morphe_Patches_v'+P('version').read_text().strip()+'.mpp'
names=[x.split('\t')[0] for x in P("qa/after.tsv").read_text().splitlines()]
allids=list(range(1,25))
defaults=[i for i in allids if P("qa/after.tsv").read_text().splitlines()[i-1].split('\t')[1]=='true']
assert len(names)==24 and len(defaults)==22
idx=names.index(P('name').read_text().strip())+1
others=[i for i in allids if i!=idx]
assert len(others)==23 and P('qa/before.tsv').read_bytes()==P('qa/after.tsv').read_bytes()
assert idx in defaults
legacy=[i for i in others if names[i-1]!='LINEのQRコードを内蔵リーダーで読み取る']
assert len(legacy)==22
targets=[row.split('\t')[2].split(',') for row in P('qa/after.tsv').read_text().splitlines()]
for beta,expected in [('beta2',legacy),('beta3',legacy),('beta4',allids)]:
 assert [i for i in allids if '3.4.0-'+beta in targets[i-1]]==expected

cases={'only':[idx], 'combined':allids,'default':defaults,'android':allids,'android-only':[idx],
       'reverse':allids[::-1],'previous-old':others,'previous-new':others,
       'beta3-old':legacy,'beta3-new':legacy,'beta2-old':legacy,'beta2-new':legacy,
       'camera':[i for i in allids if 'カメラ' in names[i-1]]+[idx],
       'speed':[i for i in allids if '軽量化' in names[i-1] or '高速化' in names[i-1]]+[idx],
       'settings':[i for i in allids if '非表示' in names[i-1]]+[idx],
       'android-default':defaults,'qr':[idx,names.index('LINEのQRコードを内蔵リーダーで読み取る')+1],
       'light':[idx,names.index('Knotの設定・検索・通知処理を軽量化')+1]}
def run(case):
 sel=cases[case];name=str(base/case);apk=name+'.apk'
 bundleIn='old.mpp' if case.endswith('-old') else 'qa/roundtrip.mpp' if case.startswith('android') else bundle
 original=case.split('-')[0]+'.apk' if case.startswith('beta') else 'original.apk'
 args=['java','-XX:ActiveProcessorCount=2','-Xmx365m','-XX:-UsePerfData','-jar','morphe.jar','patch','-p',bundleIn,'--validate','--unsigned','--save-original=OFF','-t',name+'-tmp','-o',apk,'-r',name+'.json']
 if case not in ('default','android-default'):
  args+=['--exclusive']
  for i in sel:args+=['-e',names[i-1]]
 P(apk).unlink(missing_ok=True);P(name+'.json').unlink(missing_ok=True)
 with open(name+'.log','w') as f:
  sp.run(args+[original],stdout=f,stderr=sp.STDOUT,check=True)
 r=json.load(open(name+'.json'))
 assert r['success'] and not r['failedPatches'] and all(x['success'] for x in r['stepResults']) and sorted(r['appliedPatches'])==sorted(names[i-1] for i in sel) and r['packageVersion']=='3.4.0-'+(original[:-4] if case.startswith('beta') else 'beta4'),r
 r.pop('outputPath',None)
 P(name+'.json').write_text(json.dumps(r,ensure_ascii=False,indent=2)+'\n')
 dex={}
 with zipfile.ZipFile(apk) as z,zipfile.ZipFile(original) as raw:
  assert z.testzip()==None
  for k in raw.namelist():
   if not k.endswith(('.dex','.RSA','.SF','.EC','.DSA','MANIFEST.MF')):assert z.read(k)==raw.read(k),k
  for k in z.namelist():
   if k.endswith('.dex'):
    file=P(name+'.dex'); file.write_bytes(z.read(k)); sp.run(['./dexdump','-c',file],stdout=sp.DEVNULL,stderr=sp.PIPE,check=True);file.unlink()
    dex[k]=sha(z.read(k))
 assert dex
 print(case,len(sel),'pass',sha(P(apk).read_bytes())[:15],flush=True)
 return case,dict(selection=sel,dex=dex,apk=sha(P(apk).read_bytes()))
todo=sys.argv[1:] or list(cases)
with ThreadPoolExecutor(int(os.getenv('JOBS','1'))) as ex:r=dict(ex.map(run,todo))
for a,b in [('combined','android'),('only','android-only'),('default','android-default'),('previous-old','previous-new'),('beta3-old','beta3-new'),('beta2-old','beta2-new')]:
 if a in r and b in r:assert r[a]['dex']==r[b]['dex'],(a,b,r[a],r[b])
args=['java','-Xmx345m','-XX:ActiveProcessorCount=3','-cp','bin:morphe.jar:android.jar','LinkTest']
for i in ('beta2.apk','beta3.apk','original.apk'):args.extend([i,i])
for k in r:args.extend([k.split('-')[0]+'.apk' if k.startswith('beta') else 'original.apk',str(base/k)+'.apk'])
links=sp.check_output(args,text=True);P('qa/matrix-links.txt').write_text(links)
assert links.count('unresolved=1\n')==len(r)+3 and len(set(links.splitlines()[1::2]))==1
P('qa/matrix.json').write_text(json.dumps(r,indent=2)+'\n')
print('Original resources, signatures of internal references, DEX integrity OK and selections checked:',len(r))
for k in r:
 expected='enabled' if idx in r[k]['selection'] else 'disabled'
 sp.run(['java','-cp','bin:morphe.jar','CheckDex',expected,str(base/k)+'.apk'],check=True)
