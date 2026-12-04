"""Ensure the retained/cold/recycled card paths all reach the tested runtime method."""
from dex import read
H='Lapp/hiro/yahooforecastexpand/runtime/HourlyState;'
def first(seq,target):return next(i for i,x in enumerate(seq) if x.arg==target)
def neighbors(seq,i,n=1):return seq[i-n:i+n+1]
def verify(stock,patched):
    view='Landroid/view/View;'
    for c,m,f in [('Lx82;','p','attach(Ljava/lang/Object;Landroid/view/View;)V'),
                  ('Lww7;','onResume','resume(Ljava/lang/Object;)V')]:
        before=read(stock,c,m);after=read(patched,c,m)
        assert not any(x.arg.startswith(H) for x in before)
        i=first(after,H+'->'+f);x=after[i]
        assert x.op=='INVOKE_STATIC'
        prev=after[i-1]
        if m=='p':
            assert prev.arg=='Lzm9;->a:'+view and prev.args[0]==x.args[1]
            assert after[i-2].arg=='Lx82;->o:Lj92;' and after[i-2].args[1]==x.args[0]
        else:
            assert prev.arg=='Lww7;->a:Lx82;' and prev.args[0]==x.args[0]
    reg=read(patched,'Lyw7;','R')
    i=next(i for i,x in enumerate(reg) if x.arg.startswith('Lww7;-><init>'));constructor=reg[i]
    assert reg[i-1].arg=='Lww7;' and reg[i+1].arg=='Ld16;->a(Lx06;)V' and reg[i+1].args[1]==constructor.args[0]
    assert next(x.args[0] for x in reg if x.op=='NEW_INSTANCE' and x.arg=='Lx82;')==constructor.args[1]
    changed=read(patched,'Lj92;','v')
    start='Landroid/animation/ValueAnimator;->start()V'
    assert sum(x.arg==start for x in read(stock,'Lj92;','v'))==2
    assert not any(x.arg==start for x in changed)
    for name,arrow in [('open',0x7f08020f),('close',0x7f08020e)]:
        i=first(changed,H+'->'+name+'(Landroid/animation/ValueAnimator;Landroid/view/View;)V')
        assert changed[i-1].arg=='Lzm9;->a:'+view and changed[i-1].args[0]==changed[i].args[1]
        assert 'addUpdateListener(' in changed[i-2].arg and changed[i-2].args[0]==changed[i].args[0]
        drawables=[x.arg for x in changed[:i] if x.op=='CONST' and x.arg in {str(0x7f08020f),str(0x7f08020e)}]
        assert drawables[-1]==str(arrow)
    # Stock ordinary full/payload updates and adapter detach are untouched.
    for c,m in [('Lx82;','l'),('Lx82;','q'),('Lj92;','u'),('Lqf6;','onClick'),
                ('Lof6;','k'),('Lccc;','a'),('Luw7;','invokeSuspend')]:
        assert read(stock,c,m)==read(patched,c,m),(c,m)
    print('Area-open/attach/manual animation calls and seven stock update/selection/detach paths verified.')
if __name__=='__main__':
    import sys
    verify(*sys.argv[1:])
