"""Replay adapter construction and the weekly scroll-index loop from stock and patched APK."""
import os, re, subprocess, sys
from itertools import product
tool=os.environ.get("MORPHE_CLI")
scandir=os.environ.get("QA_CLASSES")
if not tool or not scandir: raise SystemExit("Use run.sh, or set MORPHE_CLI and QA_CLASSES.")
def listing(apk,cls,method):
    out=subprocess.check_output(['java','-XX:+UseSerialGC','-Xmx230m','-XX:ActiveProcessorCount=2','-XX:-UsePerfData','-cp',scandir+':'+tool,'Scan',apk,cls,method],text=True)
    return [line for line in out.splitlines() if line and line[0].isdigit()]
def decode(lines):
    ops=[]
    for line in lines:
        m=re.fullmatch(r'(\d+) (\S+)\s*(.*)',line); pc,op,tail=m.groups()
        r=re.match(r'^(\d+(?:,\d+)*)(?:\s|$)',tail)
        regs=[] if r is None else list(map(int,r[1].split(',')))
        data=tail[r.end():].strip() if r else tail
        ops.append((int(pc),op,regs,data))
    return ops
def compose(lines):
    regs={}; result=None
    for pc,op,rr,data in decode(lines):
        r,s,t=(rr+[None]*3)[:3]
        if op=='NEW_INSTANCE':regs[r]=data
        elif op in ('CONST_4','CONST_16','CONST'):regs[r]=int(data)
        elif op in ('MOVE_OBJECT','MOVE_OBJECT_FROM16','MOVE_FROM16','MOVE'):regs[r]=regs.get(s)
        elif op in ('IGET_OBJECT','SGET_OBJECT'):regs[r]=data.split(':')[-1]
        elif op=='NEW_ARRAY' and data=='[Lam9;':regs[r]=[None]*regs[s]
        elif op=='APUT_OBJECT':regs[s][regs[t]]=regs[r]
        elif op=='FILLED_NEW_ARRAY' and data=='[Lam9;':
            used=4 if rr[-1]==0 else len(rr)
            result=[regs[i] for i in rr[:used]]
        elif op in ('MOVE_RESULT','MOVE_RESULT_OBJECT'):regs[r]=result
        elif op.startswith('INVOKE'):
            if data=='Ldo1;-><init>([Lam9;)V':
                a=regs[s];assert a and all(t is not None for t in a),a
                return a
            result='?'
    raise AssertionError('Could not find adapter constructor')
class Cursor:
    def __init__(self,data): self.data=list(data);self.index=0
    def has_next(self): return self.index<len(self.data)
    def next(self):
        if not self.has_next(): raise AssertionError('Exhausted')
        x=self.data[self.index];self.index+=1;return x
def weekly_target(lines,items,counts):
    ops=decode(lines); by_pc={op[0]:i for i,op in enumerate(ops)}
    i=next(i for i,op in enumerate(ops) if op[3]=='Ldo1;->t()Ljava/util/List;')
    r={0:0,3:0,4:"done"};last=None
    for guard in range(500):
        pc,op,rr,data=ops[i]; a,b,c=(rr+[None]*3)[:3]; i+=1
        if op.startswith('INVOKE'):
            if data=='Ldo1;->t()Ljava/util/List;':last=items
            elif 'getClass()' in data or '<init>()' in data:pass
            elif data.endswith('->iterator()Ljava/util/Iterator;'):last=Cursor(r[a])
            elif data.endswith('->hasNext()Z'):last=r[a].has_next()
            elif data.endswith('->next()Ljava/lang/Object;'):last=r[a].next()
            elif '->add(Ljava/lang/Object;)Z' in data:r[a].append(r[b]);last=True
            elif '->c()I' in data:last=counts[r[a]]
            elif data=='Lyw7;->i0(IZ)V':return r[b]
            else:raise ValueError((op,data))
        elif op in ('MOVE_RESULT_OBJECT','MOVE_RESULT'):r[a]=last
        elif op in ('MOVE_OBJECT','MOVE'):r[a]=r[b]
        elif op=='RETURN_OBJECT':return None
        elif op=='CHECK_CAST':pass
        elif op=='NEW_INSTANCE':assert data=='Ljava/util/ArrayList;';r[a]=[]
        elif op=='INSTANCE_OF':r[a]=r[b]==data
        elif op=='ADD_INT_2ADDR':r[a]+=r[b]
        elif op=='CONST_4':r[a]=int(data)
        elif op in ('GOTO','IF_NEZ','IF_EQZ'):
            taken=op=='GOTO' or (op=='IF_NEZ' and bool(r[a])) or (op=='IF_EQZ' and not r[a])
            if taken:i=by_pc[int(data.split('=')[-1])]
        else:raise ValueError((op,rr,data))
    raise AssertionError('Bad control flow')
STOCK=['Lklb;','Lx82;','Lw2c;','Lhqc;','Lof6;','Lk13;','Lxib;','Lbjb;']
FIXED=['Lklb;','Lx82;','Lof6;']
def registrations(apk,expected):
    lines=listing(apk,'Lyw7;','R');adapters=compose(lines);assert expected==adapters,(expected,adapters)
    week=listing(apk,'Luw7;','invokeSuspend')
    footer=listing(apk,'Lnw7;','invokeSuspend')
    # Lklb returns a variable number of warning/safety notices, and the ad adapter is stateful.
    for alerts,has_ad,footer_news,timeline_progress in product((0,1,2,5),(0,1),(0,1),(0,6)):
        counts=dict(zip(STOCK,[alerts,1,has_ad,1,1,1,timeline_progress,footer_news]))
        got=weekly_target(week,adapters,counts)
        expected_week_pos=alerts+(1+has_ad+1 if expected==STOCK else 1)
        assert got==expected_week_pos,(adapters,got,expected_week_pos)
        got_footer=weekly_target(footer,adapters,counts)
        assert got_footer==(expected_week_pos+1 if expected==STOCK else None),(got_footer,adapters)
    print(' | '.join(adapters),'; each of 32 row count combinations passed weekly/removed-section scroll checks')
if __name__=='__main__':
    registrations(sys.argv[1],STOCK)
    if len(sys.argv)>2:registrations(sys.argv[2],FIXED)
