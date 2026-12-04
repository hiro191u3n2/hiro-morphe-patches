"""Replay UI visibility from the compiled holder constructor tail + complete bind method."""
from test_home import listing,decode
from itertools import product
import sys
def execute(lines,hour,variant,label,ctor,previous=0):
    ops=decode(lines); targets={p:i for i,(p,_,_,_) in enumerate(ops)}
    i=0
    if ctor:
        i=next(i for i,op in enumerate(ops) if op[3]=='Li86;->Companion:Lg86;')
    visible=previous; handlers=0
    r={1:'binding',3:1,9:'holder',10:'model'}
    last=None
    for step in range(120):
        pc,op,reg,data=ops[i];a,b,c=(reg+[None]*3)[:3];i+=1
        if op=='IGET_OBJECT':
            key=data.split('->')[1].split(':')[0]
            mapping={'u':'binding','c':'variant','a':label,'b':label,'b0':'strip','c0':'icon','d0':'text','E':'logger','g':'logger2'}
            r[a]='time' if data.startswith('Li86;->a:') else mapping[key]
        elif op=='IGET_BOOLEAN':r[a]=variant
        elif op=='SGET_OBJECT' or op=='CONST_STRING':r[a]=data
        elif op in ('CONST','CONST_16','CONST_4'):r[a]=int(data)
        elif op=='NEW_INSTANCE':r[a]=data
        elif op in ('MOVE_RESULT','MOVE_RESULT_OBJECT'):r[a]=last
        elif op=='MOVE':r[a]=r[b]
        elif op.startswith('INVOKE_'):
            method=data.split('->')[1].split('(')[0]
            if method=='getHour' or method=='d':last=hour
            elif method in ('getClass','h'):last='time-holder'
            elif method=='setVisibility':
                assert r[a]=='strip';visible=r[b]
            elif method=='setOnClickListener':
                assert r[a]=='strip';handlers+=1
            elif method=='length':last=len(r[a])
            elif method=='compareTo':last=r[a]-r[b]
            elif method=='<init>' and data.startswith('Lq96;'):r[a]=r[b]
            elif method in ('<init>','setText','setBackgroundResource','setImageResource','t'):pass
            else:raise NotImplementedError(data)
        elif op in ('GOTO','IF_GE','IF_EQZ','IF_LEZ','IF_LTZ'):
            if op=='GOTO':jump=True
            elif op=='IF_GE':jump=r[a]>=r[b]
            elif op=='IF_EQZ':jump=not r[a]
            elif op=='IF_LEZ':jump=r[a]<=0
            elif op=='IF_LTZ':jump=r[a]<0
            if jump:i=targets[int(data.split('=')[-1])]
        elif op=='RETURN_VOID':return visible,handlers
        elif op=='NOP':pass
        else:raise NotImplementedError((pc,op,data))
    raise AssertionError("unexpected loop")
def test(apk,patched):
    ctor=listing(apk,'Lj92;','<init>');bind=listing(apk,'Lj92;','y')
    count=0
    for h,variant,label,recycled in product((0,10,11,17,18,23),(True,False),('今日のコーデ','日傘指数',''),(0,8)):
        expected=8 if patched or 11<=h<18 else 0
        v,k=execute(ctor,h,variant,label,True,recycled)
        assert v==expected,(h,v,expected)
        v,k=execute(bind,h,variant,label,False,recycled)
        assert v==expected,(h,v,expected)
        assert k==int(expected==0),(h,k)
        count+=1
    print('patched' if patched else 'stock',count,'hour/content/reuse combinations matched in constructor and bind')
if __name__=='__main__':
    test(sys.argv[1],False)
    if len(sys.argv)>2:test(sys.argv[2],True)
