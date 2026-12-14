"""Run on Mesa with optional argument path/to/QualityMotionShader.java.
Check fractional translation, local motion and split isolation.
The clipped analytic fixtures are synthetic. RMS does not measure perception.
"""
import sys
sys.dont_write_bytecode = True
import numpy as np
import check_motion as c
from check_motion import Pair,rms,texture

W,H=222,134
Y,X=np.indices((H,W),dtype=np.float32)
def frame(t,dx,dy,kind):
    x=X-dx*t
    y=Y-dy*t
    f=130+29*np.sin(1.04*x+.15*y)+33*np.cos(.64*y+.26*x)+17*np.sin(.5*x-.88*y)+16*np.cos(.48*y-.18*x)
    if kind==1:
        f=120+58*np.tanh(2.35*np.sin(.81*x+.18*y+.68*np.sin(.25*y)))+29*np.sin(.35*x-.51*y)
    elif kind==2:
        target=((x-111)/49)**2+((y-67)/36)**2
        mask=np.clip((1.03-target)*18,0,1)
        bg=65+17*np.sin(.27*X-.26*Y)+16*np.sin(.111*X+.65*Y)
        f=(1-mask)*bg+mask*f
    elif kind==3:
        f=texture(W,H,dx*t,dy*t)[...,0]
    return np.rint(np.clip(f,0,255)).astype('u1')[...,None].repeat(3,-1)

def check():
    rows=[]
    for kind,name in enumerate(('detail','fine lines','local','texture')):
        roi=np.s_[15:-15,15:-15] if kind!=2 else np.s_[23:-23,54:-54]
        errors=[]
        for dx,dy in ((1.5,0),(0,-2.25),(-1.75,.5),(2.5,1.25),(4.25,-.5),
                      (-3.625,.25),(.75,2.125),(3.375,-2.625),(-5.5,-1.5),
                      (-.5,0),(.25,.5),(.375,-.375)):
            a,b=(frame(t,dx,dy,kind) for t in (0,1))
            with Pair(a,b) as p:
                assert np.array_equal(p.render(0),a) and np.array_equal(p.render(1),b)
                row=[]
                for t in (.25,.5,.75):
                    out=p.render(t)
                    ref=frame(t,dx,dy,kind)
                    near=a if t<.5 else b
                    diff=np.abs(out[roi].astype(float)-ref[roi])
                    row.append([rms(out[roi],ref[roi]),rms(near[roi],ref[roi]),np.mean(diff>35)])
                errors.append(np.mean(row,axis=0))
        row=np.mean(errors,axis=0)
        print('%s RMS %.4f nearest %.4f fraction >35 %.6f'%(name,*row),flush=True)
        rows.append(row)
    print('mean',np.mean(rows,axis=0))
    return np.array(rows)

def check_split():
    for w,h in ((181,321),(320,180),(321,181)):
        cut=w//2
        for program in (c.estimate,c.mix):
            c.gl.glUseProgram(program)
            c.gl.glUniform1i(c.g.uni(program,b'uBoundary'),cut)
        a,b=texture(w,h),texture(w,h,3.375,-1.5)
        times=(.25,.5,.75)
        with Pair(a,b) as p:
            reference=[p.render(t) for t in times]
        # Change both endpoints on one side, then check the opposite half.
        left,right=np.s_[:,:cut],np.s_[:,cut:]
        for replace,keep in ((left,right),(right,left)):
            aa,bb=a.copy(),b.copy()
            aa[replace],bb[replace]=22,236
            with Pair(aa,bb) as p:
                for t,ref in zip(times,reference):
                    assert np.array_equal(p.render(t)[keep],ref[keep]),(w,h,t)
    print('PASS fractional motion, both comparison halves isolated')

if __name__=='__main__':
    results=check()
    check_split()
    if len(sys.argv)==1:
        # Fail on a return to integer-only matching (12.98 mean, 27.23 lines).
        assert results[:,0].mean()<12.0 and results[1,0]<25.0
        assert (results[:,0]<results[:,1]).all()
        assert results[:,2].mean()<.071
