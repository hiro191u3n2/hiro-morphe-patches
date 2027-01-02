from pathlib import Path
from cases269 import romaji
from collections import Counter
import sys
if len(sys.argv)==1:
    cases=[]
    for row in Path(__file__).with_name("guards.tsv").read_text().splitlines():
        y,x,p=row.split('\t')
        full=romaji(y+p)
        for n in range(6): cases.append((full[:len(full)-n],str(n),x+p))
        cases.append((romaji(y),'stop',x))
        cases.append((full[:2]+full[3:],'omission',x+p))
    with open('guard.keys','w') as k,open('guard.ref','w') as r:
        for typed,cond,y in cases:
            print(typed,file=k);print(typed,cond,y,sep="\t",file=r)
else:
    read=lambda f:Path(f).read_text().splitlines()
    base,new=map(read,sys.argv[1:])
    counts=Counter()
    d={}
    for row,a,b in zip(read("guard.ref"),base,new,strict=True):
        raw,k,y=row.split('\t')
        assert a.split('\t')[0]==b.split('\t')[0]==raw
        if raw in d:assert d[raw]==(a,b)
        d[raw]=(a,b)
        x,z=a.split('\t')[1:2],b.split('\t')[1:2]
        counts[k,'all']+=1;counts[k,'old']+=x==[y];counts[k,'new']+=z==[y]
        counts[k,'harm']+=x==[y] and z!=[y]
    print("GUARD condition, n, old, new, losses",[(k,*(counts[k,t] for t in ['all','old','new','harm'])) for k in [*'012345','stop','omission']])
