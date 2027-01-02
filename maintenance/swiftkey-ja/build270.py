"""Encode 1M paired statistics into a compact read-only model. No whole sentences."""
from pathlib import Path
import json,math,collections
S=json.loads(Path('stats270.json').read_text())
assert set(S['counts'].values())=={100000} and len(S['counts'])==10
def q(x):return json.dumps(x,ensure_ascii=False)
def tables(name, rows):
    blocks=[]
    for i in range(0,len(rows),450):
        blocks.append(q(' '.join(rows[i:i+450])))
    return 'static final String[] '+name+'=join(new String[]{'+',\n'.join(blocks)+'});\n'
def code(key):
    v=0
    for c in key:
        if c!=' ' and not 'a'<=c<='z':return 0
        v=v*27+(ord(c)-96 if c!=' ' else 0)
    return v
def log(n):return math.log2(1+n)
pen=[12]*19683
for g in sorted(S['gram'].keys()|S['wrong'].keys()):
    key=code(g)
    if not key:continue
    ok=S['gram'].get(g,0)/10
    bad=S['wrong'].get(g,0)
    pen[key]=max(0,min(15,round(10-0.97*log(ok)+min(5,1.2*log(bad/(ok+3))))))
futures=[]
for k,stop in sorted(S['soft'].items()):
    if not code(k):continue
    choices=S['next'].get(k,{})
    prior=sum(choices.values())+16
    parts=[k,str(round(100*stop))]
    for letters,n in sorted(choices.items(),key=lambda v:(-v[1],v[0]))[:9]:
        if code(letters) and n>=3:
            parts.extend([letters,str(round(100*(n+1)/prior))])
    futures.append(','.join(parts))
lex=collections.defaultdict(list)
for roman,y,s,n in S['lex']:
    if code(roman) and len(roman)>=3:
        for j in (1,2,3):
            if len(roman)-j>=2:lex[roman[:-j]].append((n,roman[-j:],s))
lexrows=[]
for key,entries in sorted(lex.items()):
    parts=[key]
    for n,r,s in sorted(entries,reverse=True)[:7]:
        parts.extend((r,s,str(int(log(n)))))
    lexrows.append(','.join(parts))
bi=collections.Counter()
for row in Path('train.tsv').open():
    s=row.strip().split('\t')[2]+'$'
    bi.update(s[i-1:i+1] for i in range(1,len(s)))
encoded=[s+chr(65+min(15,round(log(c)))) for s,c in sorted(bi.items()) if c>=5]
print("Learned contexts/partial entries/bigrams",len(futures),len(lexrows),len(encoded))
Path('Boost270Data.java').write_text("""package hiro.swiftkey;
final class Boost270Data {
static String[] join(String[] pieces){
    StringBuilder b=new StringBuilder();
    for(String s:pieces){if(b.length()>0)b.append(" ");b.append(s);}
    return b.toString().split(" ");
}
static final String COST="""+q(''.join(chr(65+n) for n in pen))+';\n'+tables('CONTEXT',futures)+tables('LEX',lexrows)+tables('BIGRAM',encoded)+"""}
""")
