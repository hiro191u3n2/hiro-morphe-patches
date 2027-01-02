"""Learn from the candidates actually emitted for independent training inputs.
Uncovered rows update the spelling model, never fabricated rival pairs.
"""
from collections import Counter
from pathlib import Path
from math import log,log2
from json import dumps
lines=lambda name:Path(name).read_text().splitlines()
a,b=lines('train.ref'),lines('train.rivals')
assert len(a)==len(b)==10000
gram,wrong,good,bad,ends=map(lambda _:Counter(),range(5))
missing=pairs=0
def tri(s):
    s='  '+s
    return [s[i-2:i+1] for i in range(2,len(s))]
def grams(s):
    return {s[i-1:i+1] for i in range(1,len(s))}|{s[-2:]+'$'}
for row,menu in zip(a,b):
    kind,raw,keys,target=row.split('\t')
    key,*options=menu.split('\t')
    assert key==raw
    absent=target not in options
    missing+=absent
    # Never treat an unfinished prefix as a spelling error.
    for k in tri(keys):gram[k]+=1+2*absent
    if int(kind) in range(1,7):
        for k in set(tri(raw))-set(tri(keys)):wrong[k]+=1+2*absent
    for k in range(1,4):ends[keys[-k:]]+=1+absent
    if absent:continue
    for other in options[:4]:
        if other==target:continue
        pairs+=1
        x,y=grams(target),grams(other)
        w=2 if target!=options[0] else 1
        for z in x-y:good[z]+=w
        for z in y-x:bad[z]+=w
assert 0<missing<len(a) and pairs>0
print('TRAIN real candidate pairs',pairs,'outside candidate list',missing)
def encode(s):
    k=0
    for c in s:
        if c!=' ' and not ('a'<=c<='z'):return -1
        k=k*27+(ord(c)-96 if c!=' ' else 0)
    return k
pen=[9]*19683
for s in gram.keys()|wrong.keys():
    k=encode(s)
    if k<0:continue
    observed=gram[s]; noisy=wrong[s]
    pen[k]=max(0,min(15,round(9-log2(1+observed)*.87+min(5,log2(1+noisy/(observed+1))*1.25))))
dest=[0]*19683
for x,f in ends.items():
    k=encode(x)
    if k>0:dest[k]=min(9,int(log2(1+f)))
pref={}
for x in sorted(good.keys()|bad.keys()):
    if good[x]+bad[x]<9: continue
    n=round(2*log((good[x]+6)/(bad[x]+6)))
    if n and all('\u3041'<=c<='\u9faf' or c=='$' for c in x):pref[x]=max(-5,min(5,n))
print("weighted candidate features",len(pref))
def pack(a):return dumps(''.join(chr(65+x) for x in a),ensure_ascii=False)
def packed(weights):
    s=''.join(k+chr(75+v)+' ' for k,v in weights.items())
    return dumps(s,ensure_ascii=False)
Path("Boost269Model.java").write_text("""package hiro.swiftkey;
import java.util.Arrays;
final class Boost269Model {
  static final String COST="""+pack(pen)+""";
  static final String END="""+pack(dest)+""";
  static final long[] keys;\n  static final byte[] weights;
  static {
    String[] rows="""+packed(pref)+""".trim().split(" ");
    keys=new long[rows.length];weights=new byte[rows.length];
    for(int i=0;i<rows.length;i++){
      String r=rows[i];
      keys[i]=(((long)r.charAt(0)<<16)|r.charAt(1))*2+(r.length()==4?1:0);
      weights[i]=(byte)(r.charAt(r.length()-1)-75);
      if(i>0&&keys[i-1]>=keys[i])throw new IllegalStateException();
    }
  }
  static int value(char a,char b,int end){
    int i=Arrays.binarySearch(keys,(((long)a<<16)|b)*2+end);
    return i<0?0:weights[i];
  }
}
""")
