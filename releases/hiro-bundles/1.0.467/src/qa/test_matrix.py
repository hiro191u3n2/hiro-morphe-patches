from pathlib import Path
from zipfile import ZipFile
import json,subprocess,sys,os,concurrent.futures
mpp, old, new, dst = map(Path,sys.argv[1:])
dst.mkdir(exist_ok=True,parents=True)
with ZipFile(mpp) as z:
    names=[line.split('\t')[2] for line in z.read("META-INF/hiro-publication/manager-catalog.tsv").decode().splitlines() if line.startswith("app.zipper.knot\t")]
assert len(names)==len(set(names))==13
def test(case):
    id,apk,selection=case
    result=dst/(id+'.json')
    out=dst/(id+'.apk')
    args=['java','-XX:-UsePerfData','-XX:ActiveProcessorCount=2','-Xmx480m','-jar',os.environ['CLI'],'patch','-p',mpp,'--validate','-o',out,'-r',result]
    if selection:
        args+=['--exclusive']
        for n in selection:args+=['-e',n]
        args+=['--unsigned']
    with (dst/(id+'.log')).open('w') as log:
        subprocess.run([*args,apk],stdout=log,stderr=subprocess.STDOUT,check=True)
    r=json.loads(result.read_text())
    assert r['success'] and not r['failedPatches'] and sorted(r['appliedPatches'])==sorted(selection or names),r
    assert all(s['success'] for s in r['stepResults']),r
    print(id,len(r['appliedPatches']),[s['step'] for s in r['stepResults']],flush=True)
for v,a in [('33',new),('32',old)]:test((v,a,[]))
cases=[('solo%02d'%i,new,[name]) for i,name in enumerate(names)]
for label,keys in [('pickers',['トークリストの順番','ジェスチャー']),('home',['トーク一覧とホーム','トークリストの検索','トーク再タップ']),('notify',['LINE 26.19.2','完全終了']),('read',['既読履歴','トークを開いた','トーク画面の']),('calls',['通話の送受話','通話終了音','ジェスチャー'])]:
    pick=[n for n in names if any(n.startswith(k) for k in keys)]
    assert len(pick)==len(keys)
    cases.append((label,new,pick))
with concurrent.futures.ThreadPoolExecutor(3) as pool:list(pool.map(test,cases))
