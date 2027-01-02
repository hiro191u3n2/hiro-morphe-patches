from cases269 import romaji, mutate, SEED
from collections import Counter
from pathlib import Path
from random import Random
import sys
stats=Counter()
allrows=Path('train.tsv').read_text().splitlines()
assert len(allrows)==10000
seen=set()
with open('train.keys','w') as k,open('train.ref','w') as g:
 for i,line in enumerate(allrows):
    domain,reading,word=line.split('\t')
    keys=romaji(reading)
    kind=i%10
    if kind==0: raw=keys
    elif kind>=7: raw=keys[:6-kind]
    else: raw=mutate(keys,kind,Random(SEED+i+12391),set(),stats,i//10)
    print(raw,file=k)
    print(kind,raw,keys,word,sep="\t",file=g)
    seen.add(keys)
print('training inputs',len(allrows),'distinct full readings',len(seen),stats)
