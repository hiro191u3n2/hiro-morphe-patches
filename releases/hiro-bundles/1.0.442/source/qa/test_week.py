from dex import read
from itertools import product
def branch_target(i):return int(i.arg.split('=')[1])
def seed(apk):
    ctor=read(apk,'Lrf6;','<init>')
    vals={};expanded=False
    for i in ctor:
        a,*args=i.args+[None]
        if i.op.startswith('CONST_'):vals[a]=int(i.arg)
        if i.arg=='Lrf6;->B:Z' and i.op=='IPUT_BOOLEAN':expanded=bool(vals[a])
    return expanded
def replay_open_branch(apk,holder):
    ins=read(apk,'Lof6;','k')
    at=next(i for i,x in enumerate(ins) if x.arg=='Lrf6;->B:Z')
    block=ins[at:at+5]
    assert [x.op for x in block]==['IGET_BOOLEAN','IF_EQZ','INVOKE_VIRTUAL','INVOKE_VIRTUAL','GOTO']
    assert block[1].args[0]==block[0].args[0] and branch_target(block[1])==branch_target(block[4])
    assert block[2].arg=='Lccc;->a()V' and block[3].arg=='Landroid/view/View;->setVisibility(I)V'
    hide=block[3].args[1]
    assert any(x.args==[hide] and x.op in ('CONST_16','CONST_4') and x.arg=='8' for x in ins[:at])
    return holder
class MockRow:
    def __init__(self,number,attached):
        self.number=number;self.attached=attached
class Cursor:
    def __init__(self,rows):self.rows=rows;self.i=0
    def has(self):return self.i<len(self.rows)
    def next(self):
        row=self.rows[self.i];self.i+=1;return row
def append_rows(apk,rows,length):
    ins=read(apk,'Lccc;','a');index={x.pc:j for j,x in enumerate(ins)};j=0
    reg={7:'host'};last=None;expanded=False
    for iteration in range(800):
        i=ins[j];j+=1
        a,b,c=(i.args+[None]*3)[:3];op=i.op;arg=i.arg
        if op=='NEW_INSTANCE':reg[a]=arg
        elif op in ('CONST_16','CONST_4'):reg[a]=int(arg)
        elif op in ('MOVE_RESULT','MOVE_RESULT_OBJECT'):reg[a]=last
        elif op=='MOVE':reg[a]=reg[b]
        elif op=='ADD_INT_LIT8':reg[a]=reg[b]+int(arg)
        elif op=='SUB_INT_2ADDR':reg[a]-=reg[b]
        elif op=='IGET':assert arg=='Lccc;->i:I';reg[a]=length
        elif op=='IGET_OBJECT':
            val={'Lccc;->e:Ljava/util/List;':rows,'Lccc;->c:Landroid/widget/LinearLayout;':'list'}
            if arg.startswith('Llv5;->a:'):reg[a]=reg[b]
            else:reg[a]=val[arg]
        elif op=='IPUT_BOOLEAN':assert arg=='Lccc;->h:Z';expanded=bool(reg[a])
        elif op.startswith('INVOKE'):
            if arg.endswith('-><init>(II)V'):pass
            elif arg.endswith('->w0(Ljava/lang/Iterable;I)Ljava/util/List;'):last=reg[a][reg[b]:]
            elif arg.endswith('->iterator()Ljava/util/Iterator;'):last=Cursor(reg[a])
            elif arg.endswith('->hasNext()Z'):last=reg[a].has()
            elif arg.endswith('->next()Ljava/lang/Object;'):last=reg[a].next()
            elif arg.endswith('->getParent()Landroid/view/ViewParent;'):last=bool(reg[a].attached)
            elif arg.endswith('->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V'):
                assert reg[a]=='list' and not reg[b].attached
                reg[b].attached=True
            else:raise AssertionError(arg)
        elif op=='CHECK_CAST':pass
        elif op in ['GOTO','IF_EQZ','IF_NEZ','IF_GE','IF_LTZ']:
            if op=='GOTO':do=True
            elif op=='IF_EQZ':do=not reg[a]
            elif op=='IF_NEZ':do=bool(reg[a])
            elif op=='IF_GE':do=reg[a]>=reg[b]
            else:do=reg[a]<0
            if do:j=index[branch_target(i)]
        elif op=='RETURN_VOID':return expanded
        else:raise AssertionError((i,iteration))
    raise AssertionError('loop')
def assert_mode_switch_graph(apk):
    ins=read(apk,'Lof6;','k')
    flags=[i for i,x in enumerate(ins) if x.arg=='Lrf6;->B:Z']
    assert len(flags)==1
    flag=flags[0]
    # When the requested mode is unchanged, skip reconstructing mode-specific rows.
    set_mode=next(i for i,x in enumerate(ins) if x.op=='IPUT_OBJECT' and x.arg=='Lrf6;->C:Lpf6;')
    unchanged=next(x for x in ins[:set_mode] if x.op=='IF_EQ')
    assert branch_target(unchanged)>ins[flag].pc
    # Map radio choices using the actual enum initializer. Vertical is ordinal 0; horizontal is ordinal 1.
    mode_enum=read(apk,'Lpf6;','<clinit>')
    names=[x.arg for x in mode_enum if x.op=='CONST_STRING']
    assert names==['VERTICAL','HORIZONTAL']
    select=next(i for i in range(set_mode,len(ins)) if ins[i].arg=='Ljava/lang/Enum;->ordinal()I')
    split=next(x for x in ins[select:] if x.op=='IF_EQZ')
    vertical_start=next(i for i,x in enumerate(ins) if x.pc==branch_target(split))
    assert any(x.op.startswith('GOTO') and branch_target(x)>ins[flag].pc for x in ins[select:vertical_start])
    horizontal=ins[select:vertical_start]
    assert any(x.arg=='Landroid/widget/CompoundButton;->setChecked(Z)V' for x in horizontal)
    assert any(x.arg=='Landroid/view/View;->setVisibility(I)V' for x in horizontal)
    assert all(x.arg!='Lccc;->a()V' for x in horizontal)
    assert any(x.arg=='Landroid/widget/CompoundButton;->setChecked(Z)V' for x in ins[vertical_start:flag])
    # If an expanded report changes between 14 and 15 days, the native binder removes or adds the last row.
    sync=next(i for i,x in enumerate(ins[flag:],flag) if x.op=='IGET_BOOLEAN' and x.arg=='Lccc;->h:Z')
    tail=ins[sync:]
    case=next(i for i,x in enumerate(tail) if x.op=='IF_NE')
    assert tail[case-1].op=='CONST_16' and tail[case-1].arg=='14'
    assert tail[case+1].arg=='Landroid/view/ViewGroup;->removeView(Landroid/view/View;)V'
    add=next(i for i,x in enumerate(tail) if x.arg=='Landroid/view/ViewGroup;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V')
    assert tail[case].pc<branch_target(tail[case])<=tail[add].pc
def test(stock,patched):
    assert_mode_switch_graph(stock)
    assert_mode_switch_graph(patched)
    assert not seed(stock)
    assert seed(patched)
    cases=0
    for apk,fixed in [(stock,False),(patched,True)]:
        for scenario,mode,length,prior in product(['fresh','restore','new_tab','reuse'],['vertical','horizontal'],[14,15],[False,True]):
            # The program stores this transient flag in the created holder. Only a previously expanded reused holder retains it.
            holder=seed(apk) or (scenario=='reuse' and prior)
            assert holder==bool(fixed or (scenario=='reuse' and prior))
            if mode=='horizontal':
                # The other mode's separate binder & listener are checked independently.
                continue
            rows=[MockRow(r,r<8) for r in range(15)]
            if replay_open_branch(apk,holder):
                assert append_rows(apk,rows,length)
                assert append_rows(apk,rows,length) # repeated bind must not duplicate attached children
            assert sum(row.attached for row in rows)==(length if holder else 8)
            assert [r.number for r in rows if r.attached]==list(range(length if holder else 8))
            cases+=1
    print('Weekly original and patched: 14/15 days in order, repeated expansion and 8-row stock default (',cases,'fixture branches).')
if __name__=='__main__':
    import sys
    test(*sys.argv[1:])
