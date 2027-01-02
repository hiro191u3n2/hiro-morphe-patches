"""Gold is consumed after prediction. Reporting has no path back to the IME."""
import sys, collections, random
from pathlib import Path
rows=lambda f: Path(f).read_text(encoding='utf8').splitlines()
labels=rows(sys.argv[1])
pred=[rows(f) for f in sys.argv[2:]]
assert all(len(p)==len(labels) for p in pred)
N=len(pred)
totals=[[[0]*10 for _ in range(3)] for k in pred]
wins=[[0]*10 for k in pred]; losses=[[0]*10 for k in pred]
paired=collections.defaultdict(int)
empty=0
for i,line in enumerate(labels):
    uid,kind,raw,target,keys=line.split('\t')
    j=int(kind)
    for k,p in enumerate(pred):
        typed,*opts=p[i].split('\t')
        assert typed==raw and len(opts)==len(set(opts)) and all(opts)
        flags=[target in opts[:1],target in opts[:3],target in opts]
        for t,v in enumerate(flags): totals[k][t][j]+=v
        if k==0:
            base=flags[0]
            empty+=not opts
        if flags[0] and not base: wins[k][j]+=1
        if base and not flags[0]: losses[k][j]+=1
        if k==N-1: paired[uid]+=int(flags[0])-int(base)
print('Scoring',len(paired),'sentences',len(labels),'inputs; missing initial menu',empty)
assert len(paired)*10==len(labels)
for k,name in enumerate(sys.argv[2:]):
    print('RESULT',name,'hits 1/3/any',[sum(s) for s in totals[k]],'wins/losses',sum(wins[k]),sum(losses[k]))
    if k in (0,N-1):
        print('FIRST',totals[k][0]);print('THREE',totals[k][1]);print('ANY',totals[k][2])
        print('GAIN',wins[k],'LOSS',losses[k])
delta=list(paired.values())
rng=random.Random(269)
ci=sorted(100*sum(rng.choices(delta,k=len(delta)))/len(labels) for _ in range(4000))
print("Paired change in percentage points, sentence bootstrap",round(sum(delta)*100/len(labels),3),round(ci[100],3),round(ci[3899],3))
