"""Run the actual pair shaders on oblique panning crops with a fixed overlay.
With a path argument, report the baseline QualityMotionShader.java measurements.
"""
import sys
import numpy as np
sys.dont_write_bytecode=True
import check_motion as c

def run(effort):
    c.gl.glUseProgram(c.estimate)
    c.gl.glUniform1i(c.g.uni(c.estimate,b'uEffort'),effort)
    rng=np.random.default_rng(2431)
    h,w=142,252
    y,x=np.indices((h,w),dtype=np.float32)
    rows=[]
    for i in range(30):
        angle=rng.uniform(.26,1.24)+rng.integers(4)*np.pi/2
        dx,dy=rng.uniform(1.75,6.2)*np.array([np.cos(angle),np.sin(angle)])
        freq=rng.uniform(-1.1,1.1,(7,2))
        amps=rng.normal(scale=15,size=(7,3))
        def frame(t):
            u,v=x-dx*t,y-dy*t
            out=128+sum(np.sin(a*u+b*v)[...,None]*rgb for (a,b),rgb in zip(freq,amps))
            out[:,110:128]=[24,203,149]
            return np.clip(np.rint(out),0,255).astype('u1')
        a,b=frame(0),frame(1)
        tile=8+4*effort
        pair=c.Pair(a,b)
        pair.grid=((w+tile-1)//tile,(h+tile-1)//tile)
        with pair:
            for phase in (.25,.5,.75):
                img=pair.render(phase)
                truth=frame(phase)
                static=np.abs(img[:,110:128].astype(float)-a[:,110:128])
                r=np.s_[16:-16,16:-16]
                rows.append([c.rms(img[r],truth[r]),c.rms((a if phase<.5 else b)[r],truth[r]),static.max()])
    err,near,_=np.mean(rows,axis=0)
    drift=np.max(rows,axis=0)[2]
    print('Effort',effort,'RMS',round(err,4),'nearest',round(near,4),'peak overlay drift',drift)
    return err,near,drift

if __name__=='__main__':
    for effort in (0,1,2):
        error,nearest,peak=run(effort)
        assert error<nearest and peak<=1
        if len(sys.argv)==1:
            assert error<(6.1,12.1,14.6)[effort]
    print('PASS moving oblique texture and static overlay at three efforts')
