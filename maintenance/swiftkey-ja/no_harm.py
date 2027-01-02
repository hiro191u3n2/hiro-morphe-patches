from pathlib import Path
import collections
def lines(f):
    return Path(f).read_text().splitlines()
total=collections.Counter()
for k in ('dev','blind','confirm','previous','extra71','guard'):
    counters=collections.Counter()
    records=(lines('guard.ref'),lines('before.guard'),lines('after.guard')) if k=='guard' else (lines(k+'.gold'),lines(k+'.old'),lines(k+'.new'))
    for line,a,b in zip(*records,strict=True):
        raw,cond,y=line.split('\t') if k=='guard' else [line.split('\t')[i] for i in (2,1,3)]
        old,new=[r.split('\t') for r in (a,b)]
        assert raw==old[0]==new[0]
        counters['inputs']+=1
        counters['changed']+=old!=new
        for n in (1,3,999):
            x=y in old[1:n+1];z=y in new[1:n+1]
            counters[f'before{n}']+=x;counters[f'after{n}']+=z
            counters[f'newmiss{n}']+=x and not z
            if x and not z:print("LOST",k,cond,n,y,old[:4],new[:4])
    print('GATE',k,dict(counters))
    if k!='guard':total.update(counters)
    assert counters['inputs']>0 and all(counters['newmiss'+str(t)]==0 for t in (1,3,999))
print('PAIRED',dict(total))
