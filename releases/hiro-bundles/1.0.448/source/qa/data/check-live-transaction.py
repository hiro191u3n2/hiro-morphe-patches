"""Check exact live-only transaction hook placement and original branches using two Scan listings."""
import re
import sys
from pathlib import Path

def listing(filename):
    out=[]
    for line in Path(filename).read_text().splitlines():
        m=re.match(r'^(\d+) (\S+) ([^ ]*)\s*(.*)$',line)
        if m: out.append((int(m[1]),m[2],m[3],m[4]))
    return out

before, after=map(listing,sys.argv[1:3])
marks={name:next(i for i,r in enumerate(after) if 'LHiroLiveObservations;->'+name+'(' in r[3]) for name in ('begin','conditionApplied','finish')}
assert sum('LHiroLiveObservations;->' in r[3] for r in after)==3
a,b,c=marks.values()
assert a<b<c
assert after[a-1][1:]==('CHECK_CAST','8','Lb10;')
assert after[a][1:3]==('INVOKE_STATIC','0,7,8,5,0')
assert after[a+1][1:3]==('MOVE_RESULT_OBJECT','1')
assert after[a+2][1:3]==('MOVE_OBJECT_FROM16','17,1')
assert after[a+3][1:]==('IF_NEZ','1','j='+str(after[a+5][0]))
assert after[a+4][1:3]==('RETURN_OBJECT','2')
assert after[a+5][3]=='Lb10;->b()Z'
assert after[b-2][1:]==('IPUT_WIDE','3,0','Lja7;->j:J')
assert after[b-4][3]=='Lz72;->s(Li86;)J'
assert after[b-1][1:3]==('MOVE_OBJECT_FROM16','1,17')
assert after[b][1:3]==('INVOKE_VIRTUAL','1,0,0,0,0')
assert after[b+1][1]=='GOTO'
assert after[c-2][1:]==('IPUT_OBJECT','1,0','Lja7;->g:Lvh;')
assert after[c-1][1:3]==('MOVE_OBJECT_FROM16','1,17')
assert after[c][1:3]==('INVOKE_VIRTUAL','1,0,0,0,0')
assert after[c+1][1:3]==('RETURN_OBJECT','2')
omit=set(range(a,a+5))|{b-1,b,c-1,c}
# DEX requires a 4-byte-aligned switch payload; these injected instructions add an
# odd number of code units, so dexlib inserts one non-target alignment nop at the end.
if after[-2][1]=="NOP" and after[-1][1]=="PACKED_SWITCH_PAYLOAD" and before[-2][1]!="NOP":
    omit.add(len(after)-2)
kept=[i for i in range(len(after)) if i not in omit]
assert len(kept)==len(before)
# Map each target to its original operation; old branches to the original return must
# enter the finish hook first. Other entry points stay in the original switch arm.
mapping={after[i][0]:before[j][0] for j,i in enumerate(kept)}
mapping[after[c-1][0]]=mapping[after[c+1][0]]
for old,i in zip(before,kept):
    _,op,regs,ref=after[i]
    if ref.startswith('j='): ref='j='+str(mapping[int(ref[2:])])
    assert old[1:]==(op,regs,ref),(old,after[i])
assert sum('j='+str(after[c-1][0])==row[3] for row in after)>=2
print(f'{len(before)} original instructions and branch destinations retained; all live success and error paths converge on finish; sibling switch arms unchanged.')
