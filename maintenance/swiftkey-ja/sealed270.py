from pathlib import Path
import sys
def rows(file):
    for line in Path(file).open():yield line.rstrip('\n').split('\t')
sounds=set()
surfaces=set()
for i,row in enumerate(rows('million.ref')):
    if i%10==0:
        sounds.add(row[2])
        surfaces.add(row[3])
assert i==999999 and len(sounds)==len(surfaces)==100000
for fname in ('gold.tsv','prior.gold','blind.gold'):
    for uid,c,x,y,k in rows(fname):
        surfaces.add(y); sounds.add(k)
skip=set()
for uid,c,x,y,k in rows('test.gold'):
    if c!='0':continue
    if y in surfaces or k in sounds:skip.add(uid)
    sounds.add(k);surfaces.add(y)
print('Sealed overlaps removed by sentence',len(skip))
assert len(skip)<20 and len(set(x[0] for x in rows('test.gold')))==440
with open('unseen.keys','w') as a, open('unseen.gold','w') as b:
    for uid,c,x,y,k in rows('test.gold'):
        if uid in skip:continue
        print(x,file=a)
        print(uid,c,x,y,k,file=b,sep='\t')
