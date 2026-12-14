#!/usr/bin/env python3
"""Exercise the enhanced SDR fragment in Mesa through an external texture.

Run python3 tests/shader/plus.py. No device or video files required.
A larger change relative to Standard measures visibility, not fidelity.
"""
from contextlib import ExitStack
import sys

import numpy as np
sys.dont_write_bytecode = True
import check_shader as g

assert g.EXT in g.programs
p=g.programs[g.EXT]
for name in 'uBoost uCompareX uFace uPastCount uPast2 uPast3 uPast4'.split():
    assert g.uni(p,name.encode())>=0,name
size=(96,64)
w,h=size
y,x=np.indices((h,w))
rng=np.random.default_rng(77034)

def texture(t):
    a=x-.38*t+np.sin(.27*y)
    b=y-.19*t+np.cos(.18*x)
    gray=125+34*np.cos(a*1.55)+29*np.cos(.7*b)+22*np.sin(1.08*a+1.43*b)
    return g.rgba(np.rint(gray))

def render(src,scale=2,boost=2,ai=True,multi=True,restore=1.,kind=g.EXT,**kw):
    out=(round(src.shape[1]*scale),round(src.shape[0]*scale))
    return g.draw(src,out,1.,kind,unorm=True,boost=boost,ai=ai,
                  multi=multi,restore=restore,**kw)*255.

def check_spatial(scale):
    src=texture(0)
    baseline,high,maximum=[render(src,scale,boost=b) for b in (0,1,2)]
    assert np.array_equal(maximum,render(src,scale,kind=g.T))
    delta1=g.rms(high-baseline)
    delta2=g.rms(maximum-baseline)
    print('Scale',scale,'strong/max RGB+A RMS change vs Standard',round(delta1,3),round(delta2,3))
    assert 1<delta1<delta2
    assert not np.array_equal(maximum,render(src,scale,ai=False))
    raw=g.draw(src,maximum.shape[:2][::-1],None,g.EXT,unorm=True)*255
    for boost in (0,1,2):
        split=render(src,scale,boost=boost,compare=w*scale//2)
        assert np.array_equal(split[:,:w*scale//2],raw[:,:w*scale//2])
        actual=render(src,scale,boost=boost)
        assert np.array_equal(split[:,w*scale//2:],actual[:,w*scale//2:])
    # True constants, including chromatic and partially transparent values.
    for rgba in [(0,0,0,255),(255,255,255,255),(174,120,97,161),(24,113,226,12)]:
        out=render(np.full((24,24,4),rgba,'u1'),scale,face=(18.,18.,16.,20.))
        assert np.all(out==rgba)
    # Strong and maximum keep correction bounded relative to the raw sample.
    for image in (src,rng.integers(0,256,(h,w,4),dtype='u1')):
        linear=g.draw(image,maximum.shape[:2][::-1],None,g.EXT,unorm=True)*255
        for mode,bound in ((1,.098),(2,.155)):
            result=render(image,scale,boost=mode,face=(60,70,40,50))
            assert np.max(np.abs(result-linear))<=np.ceil(bound*255)
            assert np.array_equal(result[:,:,3],linear[:,:,3])
    step=g.rgba(np.where(x>=w//2,225,31))
    edge=render(step,scale)[h*scale//2,:,0]
    assert np.all(np.diff(edge)>=0) and edge.min()==31 and edge.max()==225,edge
    # A selected boost now remains active in the spatial fallback. Host
    # passes zero for ineligible high-resolution and receding video. Avoid
    # invoking the AI when native size, reduced effort, or restore disabled.
    for args in ({'scale':1},{'scale':1.125},{'tier':2},{'restore':0.}):
        dst=render(src,boost=2,**args)
        assert np.array_equal(dst,render(src,boost=2,ai=False,multi=False,**args))
        assert not np.array_equal(dst,render(src,boost=0,**args))
    assert np.array_equal(render(src,scale=.5,boost=2),render(src,scale=.5,boost=0))
    # Reduced effort has a four-tap spatial path. No AI or motion work.
    light=render(src,scale,tier=1,boost=2,restore=.55)
    assert np.array_equal(light,render(src,scale,tier=1,boost=2,restore=.55,ai=False,multi=False))
    assert not np.array_equal(light,render(src,scale,tier=1,boost=0,restore=.55))
    assert np.max(np.abs(light-raw))<=np.ceil(.131*255)
    print('PASS raw/corrected split, color ceiling, alpha, extrema, gating')

def subject():
    src=texture(0)
    point=(96.,64.,32.,40.)
    before=render(src)
    after=render(src,face=point)
    yy,xx=np.indices(before.shape[:2])
    xx=(xx+.5-point[0])/point[2]
    yy=(yy+.5-point[1])/point[3]
    eyes=(np.abs(np.abs(xx)-.36)<.16)&(np.abs(yy-.18)<.10)
    hair=(np.abs(xx)<.5)&(yy>.8)&(yy<1.15)
    clothes=(np.abs(xx)<.9)&(yy< -1.4)&(yy> -1.6)
    outside=(np.abs(xx)>2.65)
    for label,mask in (('eye',eyes),('hair',hair),('clothes',clothes)):
        v=g.rms(after[mask]-before[mask])
        print(label,'local focus RMS change',round(v,3))
        assert v>.1
    assert np.array_equal(before[outside],after[outside])
    smooth=g.rgba(np.rint(149+10*np.sin(1.16*x)+6*np.cos(1.23*y)))
    skin=(np.abs(xx)<.51)&(yy<-.23)&(yy>-.70)
    linear=g.draw(smooth,(192,128),None,g.EXT,unorm=True)*255
    plain=g.rms((render(smooth)-linear)[skin])
    guarded=g.rms((render(smooth,face=point)-linear)[skin])
    print('Skin deviation w/o and with portrait guard',round(plain,3),round(guarded,3))
    assert guarded<plain

def sequence(inputs,depth,scale=2,**kw):
    out=(w*scale,h*scale)
    result=[]
    with ExitStack() as stack:
        history=[stack.enter_context(g.History(out)) for _ in range(depth)]
        for t,src in enumerate(inputs):
            active=[history[(t-j-1)%depth] for j in range(min(depth,t))]
            result.append(render(src,scale,history=active[0] if t else None,
                                 past=active[1:],save_to=history[t%depth],update=False,**kw))
    return np.stack(result)[...,0]

def denoise():
    noise=np.random.default_rng(3819)
    # Co-located low-contrast observations are independent of the
    # registration check. Check both spatial error and frame-to-frame noise.
    for sigma in (3.,5.):
        frames=[g.rgba(np.rint(120+noise.normal(0,sigma,(h,w)))) for _ in range(16)]
        a,b=[sequence(frames,n)[4:,6:-6,6:-6] for n in (1,4)]
        vals=[g.rms(i-120.) for i in (a,b)]
        flicker=[g.rms(np.diff(i,axis=0)) for i in (a,b)]
        print('Noise sigma',sigma,'1 vs 4 prior RMS',np.round(vals,3),
              'frame delta RMS',np.round(flicker,3))
        assert vals[1] < vals[0] and flicker[1] < flicker[0]

def feedback():
    # A slow subpixel pan keeps even t-4 within the one-source-pixel match radius.
    frames=[texture(t*.28) for t in range(8)]
    seq=[sequence(frames,n) for n in range(1,5)]
    for depth in range(1,4):
        d=seq[depth]-seq[depth-1]
        assert not np.any(d[:depth])
        count=np.count_nonzero(d[depth:])
        print('Influence of prior',depth+1,'pixels',count,'RMS',round(g.rms(d),4))
        assert count>0
    for kw in ({'multi':False},{'boost':0}):
        assert np.array_equal(sequence(frames,4,**kw),sequence(frames,1,**kw))
    for scale in (2,3):
        bright=g.rgba(rng.integers(185,241,(h,w)))
        old=[g.rgba(rng.integers(15,52,(h,w))) for i in range(4)]
        assert np.array_equal(sequence(old+[bright],4,scale)[-1],render(bright,scale)[...,0])
        flat=g.rgba(np.full_like(x,101))
        assert np.all(sequence(frames+[flat],4,scale)[-1]==101)
        moving=[g.rgba(np.where((x>=i)&(x<i+13)&(y>=10)&(y<40),222,28)) for i in (7,22,37,52,69,41,13,74)]
        now=sequence(moving,4,scale)
        fresh=np.stack([render(k,scale)[...,0] for k in moving])
        mask=(fresh==222)|(fresh==28)
        assert g.maxabs((now-fresh)[mask])==0
        static=sequence([frames[0]]*24,4,scale)
        residual=np.diff(static[-5:],axis=0)
        print('Static',scale,'x: last 5 RMS drift',round(g.rms(residual),4),'peak',g.maxabs(residual))
        assert g.rms(residual)<.5 and g.maxabs(residual)<=3.
    print('PASS four earlier frames, history gating, cuts, moving objects and stillness')


def split_modes():
    # Force a build without the large network, just as the host does after a
    # shader failure. Both variants must link with these uniforms active.
    saved=g.programs[g.EXT]
    base=g.program(g.fs.replace('#version 300 es\n','#version 300 es\n#define HIRO_BASE\n'))
    count=0
    try:
        for program in (base,saved):
            g.programs[g.EXT]=program
            for name in (b'uBoost',b'uCompareX'):
                assert g.uni(program,name)>=0
            if program==base:
                for name in (b'uMultiSr',b'uAiSr',b'uFace'):
                    assert g.uni(program,name)<0
            src=texture(0)
            for factor in (1.,1.125,1.25,2.,3.):
                out=(round(w*factor),round(h*factor))
                half=out[0]//2
                raw=g.draw(src,out,None,g.EXT,unorm=True)*255.
                for level in (0,1,2):
                    restore=0. if factor<1.25 or level==2 else (1. if level==0 else .55)
                    for b in (0,1,2):
                        whole=render(src,factor,tier=level,boost=b,restore=restore)
                        split=render(src,factor,tier=level,boost=b,restore=restore,compare=half)
                        assert np.array_equal(split[:,:half],raw[:,:half])
                        assert np.array_equal(split[:,half:],whole[:,half:])
                        assert np.any(whole[:,half:]!=raw[:,half:])
                        if b:
                            plain=render(src,factor,tier=level,boost=0,restore=restore)
                            assert np.any(whole!=plain)
                        count+=1
    finally:
        g.programs[g.EXT]=saved
    print('PASS',count,'split cases on full and fallback programs with all load levels')

if __name__=='__main__':
    split_modes()
    for factor in (2,3):
        check_spatial(factor)
    subject()
    denoise()
    feedback()
