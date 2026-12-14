"""Run the actual GLES3 pairwise shaders on synthetic panning textile motifs.
Optional argv[1] points to the previous QualityMotionShader.java for comparison.
The line phases depend continuously on (x, y, t), including between input frames.
"""
import sys
import numpy as np
sys.dont_write_bytecode = True
from check_motion import Pair, rms

H,W = 151,265
Y,X = np.indices((H,W),dtype=np.float32)
ROI = np.s_[20:-20,20:-20]
def motif(angle, pitch, dx, dy, t, overlay):
    x, y = X-dx*t, Y-dy*t
    a, b = np.cos(angle), np.sin(angle)
    u, v = a*x+b*y, a*y-b*x
    yarn = np.tanh(1.3*np.cos((2*np.pi/pitch)*u + 1.25*np.cos(.24*v)))
    weave = np.cos(.92*v+.7*np.sin(.1*u)) * np.sin(.37*u-.27*v)
    mark = np.sin(.27*x+.11*y)+np.cos(.32*x-.33*y)
    luma = 119 + 42*yarn + 33*weave + 17*mark
    rgb = np.stack([luma-9*np.sin(.43*y),luma,luma+9*np.cos(.37*x)],axis=2)
    if overlay:
        rgb[:,W//2-9:W//2+9] = (242,16,7)
    return np.rint(np.clip(rgb,0,255)).astype('u1')

def measure(lo, hi, seed, count=36):
    rng = np.random.default_rng(seed)
    scores = []
    drift = []
    for i in range(count):
        angle = rng.uniform(0,np.pi)
        pitch = rng.uniform(4.5,9.5)
        theta = rng.uniform(-np.pi,np.pi)
        dx,dy = rng.uniform(lo,hi)*np.array([np.cos(theta),np.sin(theta)])
        def make(t):
            return motif(angle,pitch,dx,dy,t,i%3==0)
        a,b = make(0),make(1)
        with Pair(a,b) as p:
            for t in (.2,.4,.5,.6,.8):
                out = p.render(t)
                if i%3==0:
                    region = np.s_[:,W//2-9:W//2+9]
                    drift.append(np.abs(out[region].astype(float)-a[region]))
                old,truth,pred = (a if t<.5 else b)[ROI], make(t)[ROI], out[ROI]
                scores.append([rms(pred,truth),rms(old,truth),np.mean(np.abs(pred.astype(float)-truth)>35)])
    print("Static overlay peak %.1f >1 %d"%(np.max(drift),np.sum(np.array(drift)>1)))
    if len(sys.argv)==1:
        assert np.max(drift)<=1, "Stationary overlay contamination"
    result = np.mean(scores,axis=0)
    print('%g..%g px RMS %.4f nearest %.4f fraction >35 %.5f' %(lo,hi,*result),flush=True)
    return result

if __name__=='__main__':
    small = measure(.45,5.75,47)
    large = measure(6.25,11.75,53)
    if len(sys.argv)==1:
        # 1.0.511 scores 14.11 and 27.67 on the same seeded translations.
        assert small[0]<12.5 and small[2]<.07
        assert large[0]<27.4 and large[2]<.21
        print('PASS panning threads and static color guard')
