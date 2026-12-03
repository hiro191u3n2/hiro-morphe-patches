import os,sys,subprocess as sp,json
from pathlib import Path
from zipfile import ZipFile
from concurrent.futures import ThreadPoolExecutor
mpp,apk,cli=sys.argv[1:];w=Path('next/build')
with ZipFile(mpp) as z: names=[s.split('\t')[-1] for s in z.read('META-INF/hiro-publication/manager-catalog.tsv').decode().splitlines() if s.startswith('app.zipper.knot\t')]
cold='完全終了後のLINEの起動を高速化';order='トーク一覧とホームの4項目を個別に非表示'
def run(item):
 mode,items=item
 with (w/f'{mode}.log').open('w') as log:
  r=sp.run(['java','-Xmx600m','-jar',cli,'patch','-p',mpp,'--exclusive',*[v for name in items for v in ('-e',name)],'--validate','-t',w/('tmp-'+mode),'-r',w/(mode+'.json'),'-o',w/(mode+'.apk'),apk],stdout=log,stderr=log)
 if r.returncode: raise Exception(mode+': '+(w/f'{mode}.log').read_text()[-2000:])
 d=json.loads((w/f'{mode}.json').read_text());assert d['success'] and len(d['appliedPatches'])==len(items) and all(i['success'] for i in d['stepResults']),(mode,d)
 print(mode,len(items),flush=True)
with ThreadPoolExecutor(2) as pool:list(pool.map(run,[('all',names),('cold',[cold]),('header',[order])]))
