"""Listwise choice within whole real menus; keep is a supervised option."""
from math import exp,sqrt
from pathlib import Path
import random,json,sys
def train(name):
    menus=[]
    absent=skipped=pairs=0
    for ref,file in zip(open(name+'.ref'),open(name+'.menus'),strict=True):
        cond,raw,full,label=ref.rstrip().split('\t')
        key,*opts=file.rstrip().split('\t');assert raw==key
        if len(opts)<2:
            skipped+=1;continue
        y=keep=-1;rows=[]
        for i,opt in enumerate(opts):
            word,vector=opt.rsplit(':',1)
            base,*v=map(int,vector.split(','))
            if base:keep=i
            if word==label:y=i
            assert len(v)==35
            rows.append(v)
        assert keep>=0
        if y<0:absent+=1
        else:pairs+=len(opts)-1
        # Missing targets are an abstention example, never a synthetic rival.
        menus.append((rows,keep if y<0 else y,0.18 if y<0 else 1.0))
    w=[0.0]*35;g=[1.0]*35;rng=random.Random(270)
    for ep in range(4):
        rng.shuffle(menus)
        for rows,y,weight in menus:
            z=[sum(a*b for a,b in zip(w,v)) for v in rows]
            high=max(z);p=[exp(x-high) for x in z];total=sum(p)
            d=[0.0]*35
            for i,row in enumerate(rows):
                err=((i==y)-p[i]/total)*weight
                for j,v in enumerate(row):d[j]+=err*v
            for j,e in enumerate(d):
                e-=.12*w[j];g[j]+=e*e
                w[j]+=.037*e/sqrt(g[j])
    info=dict(W=w,n=len(menus),skipped=skipped,absent=absent,pairs=pairs)
    Path(name+'.json').write_text(json.dumps(info))
    print('Ranker shard',name,info['n'],skipped,absent,pairs,flush=True)
def combine(files):
    models=[json.loads(Path(f).read_text()) for f in sorted(files)]
    meta={k:sum(m[k] for m in models) for k in ('n','skipped','absent','pairs')}
    print('GROUPWISE',meta)
    w=[round(sum(m['W'][j]*m['n'] for m in models)*200/meta['n']) for j in range(35)]
    print("weights",w)
    Path("Boost270Weights.java").write_text("package hiro.swiftkey;\nfinal class Boost270Weights { static final int CUT=120; static final int[] W={"+','.join(map(str,w))+"}; }\n")
if sys.argv[1]=='fit':train(sys.argv[2])
else:combine(sys.argv[2:])
