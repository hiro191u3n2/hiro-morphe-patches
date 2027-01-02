"""Release criteria. Require net coverage, leading-rank preservation and invariants."""
from pathlib import Path
def read(name):
    return [s.split("\t") for s in Path(name).read_text().splitlines()]
def delta(label,old,new):
    n=[0]*3
    usual=0
    for (_,c,raw,y,_),a,b in zip(read(label),read(old),read(new),strict=True):
        assert a[0]==b[0]==raw
        assert set(a[1:])<=set(b[1:]), "old candidate was lost"
        for j,lim in enumerate([1,3,1000]):
            change=int(y in b[1:lim+1])-int(y in a[1:lim+1])
            n[j]+=change
            if j==0 and c=='0':usual+=change
    print('QUALITY',label,'top1/top3/menu',n,'normal',usual)
    assert n[0]>=0 and n[1]>=0 and n[2]>0 and usual>=0,'stop: quality regression'
delta('gold.tsv','old.tsv','full.tsv')
delta('blind.gold','baseline.blind','built.blind')
delta('prior.gold','baseline.prior','built.prior')
delta('unseen.gold','baseline.unseen','built.unseen')
for (_,k,y),a,b in zip(read('guard.ref'),read('previous.guard'),read('next.guard'),strict=True):
    if k in ('0','stop') and a[1:2]==[y]:assert b[1:2]==[y],"lost a complete literal"
print('QUALITY RELEASE PASS')
