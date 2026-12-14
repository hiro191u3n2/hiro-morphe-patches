#!/usr/bin/env python3
"""Run Mesa GLES SR pixel tests with python3 tests/shader/super.py.
Optionally use --reference path/to/1.0.505/source/quality/QualityShader.java.
These off-device synthetic charts exercise the signed reconstruction passes.
Pixel RMS uses 8-bit code values and measures an area-reduction inverse problem.
"""
import argparse
import ctypes
import json
from pathlib import Path
import re
import sys
import numpy as np

sys.dont_write_bytecode = True
parser = argparse.ArgumentParser()
parser.add_argument('--reference', type=Path)
parser.add_argument('--shader', type=Path)
parser.add_argument('--probe', action='store_true')
opt = parser.parse_args()
sys.argv[:] = sys.argv[:1] + ([str(opt.shader)] if opt.shader else [])
import check_shader as g

assert g.EXT in g.programs
modes = [(False,False),(True,False),(False,True),(True,True)]
if not opt.probe:
    for name in (b'uMultiSr', b'uAiSr'):
        assert g.uni(g.programs[g.EXT],name)>=0, name


def draw(src, scale, mode, history=None, kind=g.EXT, **kw):
    if src.ndim==2:
        src=g.rgba(src)
    h,w=src.shape[:2]
    out=(w*scale,h*scale)
    kw.setdefault('restore', .66 if scale==2 else 1.)
    kw.setdefault('unorm', True)
    return g.draw(src,out,1 if scale>1 else .35,kind,history=history,
                  multi=mode[0], ai=mode[1], **kw)*255


def clip(name, scale, offset, n=6):
    # Render directly to the target lattice at fractions of the source spacing,
    # then integrate non-overlapping pixel areas and quantize to obtain input.
    h,w=48,80
    yy,xx=np.indices((h*scale,w*scale))
    for i in range(n):
        d=(i-1.25)*offset
        x=(xx+.5)/scale-.5-d
        y=(yy+.5)/scale-.5
        if name=='strokes':
            # Sloped high-contrast strokes with feathered edges.
            signed=np.abs((x+1.13*np.sin(.28*y)+.115*y)%11-5.5)-2.37
            fine=125+79*np.tanh(2.14*signed)
        elif name=='chirp':
            # Spatial frequencies from broad contours toward Nyquist.
            phase=.025*x+.00285*(x+1.3*np.sin(.15*y))**2+.08*y
            fine=118+56*np.sin(2*np.pi*phase)
        elif name=='texture':
            # Uneven ridges in several directions and at different scales.
            y=y+.63*d
            fine=129+19*np.cos(.42*x-1.94*y)+26*np.sin(1.22*x+.54*y)
            fine+=23*np.sin(1.75*x-.93*y)+17*np.sin(.19*x+.23*y)
        else:
            raise ValueError(name)
        src=np.rint(fine.reshape(h,scale,w,scale).mean((1,3))).astype(np.uint8)
        yield src, fine


def chart(name, scale, speed, vertical, kind=g.EXT):
    samples=list(clip(name,scale,speed))
    if vertical:
        samples=[(a.T,b.T) for a,b in samples]
    out=samples[0][1].shape[::-1]
    errors=[]
    data=[]
    for mode in modes:
        with g.History(out) as hist:
            frames=[]
            delta=[]
            for i,(src,ideal) in enumerate(samples):
                img=draw(src,scale,mode,hist,kind)[...,0]
                frames.append(img)
                if i:
                    border=3*scale
                    delta.append((img-ideal)[border:-border,border:-border])
            assert hist.copies==len(samples)
        errors.append(g.rms(np.stack(delta)))
        data.append(np.stack(frames))
    assert np.array_equal(data[0][0],data[1][0]) and np.array_equal(data[2][0],data[3][0])
    changes=[g.rms(a[1:]-data[0][1:]) for a in data[1:]]
    print('%dx %s %+5.2f %s  RMS'%(scale,name,speed,'y' if vertical else 'x'),
          ' '.join('%.4f'%e for e in errors),'    delta',' '.join('%.4f'%v for v in changes),flush=True)
    return np.array(errors),np.array(changes),data


def charts():
    print('RMS vs original | baseline, multi, AI, both | RMS change vs baseline')
    rows=[]
    for scale in (2,3):
        for speed in (.33,-.33,.5,-.5):
            for vertical in (False,True):
                errors,deltas,frames=chart('strokes',scale,speed,vertical)
                rows.append((errors,deltas))
                if speed==.5 and not vertical:
                    _,_,alt=chart('strokes',scale,speed,vertical,g.T)
                    for a,b in zip(frames,alt):
                        assert g.maxabs(a-b)<=1
        for name in ('chirp','texture'):
            for speed,vertical in ((.5,False),(-.33,True)):
                errors,deltas,_=chart(name,scale,speed,vertical)
                rows.append((errors,deltas))
    err=np.stack([r[0] for r in rows])
    changes=np.stack([r[1] for r in rows])
    print('Mean clip RMS:',np.round(err.mean(0),4),
          'improved clips:',(err[:,1:]<err[:,:1]).sum(0),'of',len(err))
    if opt.probe:
        return
    assert np.all(changes.mean(0)>.02)
    assert err[:,1].mean()<err[:,0].mean()
    assert err[:,2].mean()<err[:,0].mean()
    assert err[:,3].mean()<err[:,0].mean()

charts()


def state_checks(kind):
    # Reference parity when disabled, or when the host path is ineligible.
    saved=g.programs[kind]
    ref=None
    if opt.reference:
        parts=re.findall(r'^\s*(".*")\s*[+;]\s*$',opt.reference.read_text(),re.M)
        code=''.join(json.loads(p) for p in parts)
        if kind==g.T:
            code=code.replace('#extension GL_OES_EGL_image_external_essl3 : require\n','').replace('samplerExternalOES','sampler2D')
        ref=g.program(code)
    base_source=(g.fs if kind==g.EXT else g.regular).replace(
        '#version 300 es\n','#version 300 es\n#define HIRO_BASE\n')
    fallback=g.program(base_source)
    h,w=28,46
    rng=np.random.default_rng(90671)
    c=rng.integers(0,256,(h,w,4),dtype=np.uint8)
    d=rng.integers(0,256,(h,w,4),dtype=np.uint8)
    for scale in (1,2,3):
        out=(w*scale,h*scale)
        with g.History(out) as history:
            draw(c,scale,modes[0],history,kind)
            for tier,restore in ((0,1),(0,0),(1,.55),(2,1)):
                def run(mode):
                    return draw(d,scale,mode,history,kind,restore=restore,tier=tier,update=False,unorm=False)
                before=run(modes[0])
                g.programs[kind]=fallback
                try:
                    reduced=run(modes[3])
                finally:
                    g.programs[kind]=saved
                assert g.maxabs(before-reduced)<.002
                if ref:
                    g.programs[kind]=ref
                    try:
                        expected=run(modes[0])
                    finally:
                        g.programs[kind]=saved
                    assert g.maxabs(before-expected)<.002
                active=run(modes[3])
                if not (scale>1 and tier==0 and restore>0):
                    assert np.array_equal(before,active), (scale,tier,restore)
            # Bound the signed residual with the same source RGB envelope as
            # the spatial pass. An alpha or chromaticity change is unintended.
            active=draw(d,scale,modes[3],history,kind,update=False,unorm=False)
            base=g.draw(d,out,None,kind)*255
            low,high=base.copy(),base.copy()
            for axis in (0,1):
                n=base.shape[axis]
                for direction in (-1,1):
                    other=np.take(base,(np.arange(n)+direction*scale).clip(0,n-1),axis=axis)
                    np.minimum(low,other,out=low)
                    np.maximum(high,other,out=high)
            assert np.isfinite(active).all() and g.maxabs(active-base)<.04401*255
            assert (active<=high+.002).all() and (active>=low-.002).all()
            assert np.array_equal(active[...,3],base[...,3])
            for rgb in ((0,0,0,255),(255,255,255,255),(135,14,162,71)):
                solid=np.full_like(c,rgb)
                assert g.maxabs(draw(solid,scale,modes[3],history,kind,update=False)-rgb)==0
        # Alternate incompatible 10-bit signals, with the SR flags forced on.
        hlg=g.fs.replace('#version 300 es\n','#version 300 es\n#define HIRO_HLG\n')
        if kind==g.T:
            hlg=hlg.replace('#extension GL_OES_EGL_image_external_essl3 : require\n','').replace('samplerExternalOES','sampler2D')
        g.programs[kind]=g.program(hlg)
        try:
            with g.History(out,ten=True) as history:
                def ten(mode,src,update=False):
                    return g.draw(src,out,1,kind,history=history,update=update,restore=1,
                                  multi=mode[0],ai=mode[1],ten=True)
                src=rng.integers(0,1024,(h,w,3))
                ten(modes[0],src,True)
                assert np.array_equal(ten(modes[0],1023-src),ten(modes[3],1023-src))
        finally:
            g.programs[kind]=saved
    print('PASS', 'external EGLImage' if kind==g.EXT else '2D',
          'native, inactive, lower tier, HLG, bounded RGB, alpha, solids',
          'and reference' if ref else '')


def continuity():
    h,w=48,80
    rng=np.random.default_rng(5688)
    y,x=np.indices((h,w))
    for scale in (2,3):
        out=(w*scale,h*scale)
        for ai in (False,True):
            mode=True,ai
            with g.History(out) as history:
                # Test disjoint luma cut and a uniform background after texture.
                draw(rng.integers(8,63,(h,w)),scale,mode,history)
                bright=rng.integers(179,224,(h,w))
                assert np.array_equal(draw(bright,scale,mode,history),draw(bright,scale,mode))
                assert np.all(draw(np.full((h,w),101),scale,mode,history)[...,:3]==101)
            with g.History(out) as history:
                # Fast edges, a direction change, and a jump. Any part of the
                # old object outside the current edge must disappear immediately.
                trails=[]
                for column in (23,30,37,44,51,42,33,25,15,63):
                    rect=np.where((x>=column)&(x<column+12)&(y>=9)&(y<39),220,25)
                    now=draw(rect,scale,mode,history)
                    fresh=draw(rect,scale,mode)
                    delta=now-fresh
                    # Only the current edge can differ from a one-frame
                    # reconstruction. The uncovered background must be exact.
                    flat=(fresh[...,0]==25)|(fresh[...,0]==220)
                    assert g.maxabs(delta[flat])==0
                    trails.append(g.maxabs(delta))
                assert max(trails)<=3, trails
            with g.History(out) as history:
                # Quantized real history is a recursive signal. A still frame
                # should settle, including when the prior output used AI.
                drift=residue=peak=0.
                for name in ('strokes','texture','chirp'):
                    history.valid=False
                    src=next(clip(name,scale,0))[0]
                    seq=np.stack([draw(src,scale,mode,history)[...,0] for _ in range(30)])
                    delta=np.diff(seq[-6:],axis=0)
                    drift=max(drift,g.rms(seq[0]-seq[-1]))
                    residue=max(residue,g.rms(delta))
                    peak=max(peak,g.maxabs(delta))
                print('Static %dx AI=%s first-last RMS %.4f final RMS %.4f peak %.1f, moving edge max %.1f'%
                      (scale,ai,drift,residue,peak,max(trails)))
                if not opt.probe:
                    assert drift<.5 and residue<.10 and peak<=1
    print('PASS warmup, hard cut, disappearance, moving rectangle and stationary sequence')


for kind in (g.T,g.EXT):
    state_checks(kind)
continuity()


def rotated_and_fractional():
    # The decoder producer may rotate the coded axes relative to framebuffer
    # history. Reuse the worker's actual matrix vertex transform, including
    # rotation of the input's x motion onto the displayed vertical axis.
    current=g.programs[g.EXT]
    vertex=g.vs
    source=(Path(__file__).resolve().parents[2]/'quality'/'QualityGl.java').read_text()
    source=source.split('private static final String VERTEX =')[1].split('private EGLDisplay')[0]
    g.vs=''.join(json.loads(s) for s in re.findall(r'^\s*(".*")\s*[+;]\s*$',source,re.M))
    rotated=g.program(g.fs)
    g.vs=vertex
    g.gl.glUseProgram(rotated)
    p=g.uni(rotated,b'uTransform')
    assert p>=0
    transform=g.api(g.gl,'glUniformMatrix4fv',None,g.I,g.I,g.U,g.V)
    matrix=(g.F*16)(0,-1,0,0, 1,0,0,0, 0,0,1,0, 0,1,0,1)
    transform(p,1,0,ctypes.byref(matrix))
    w,h=80,48
    inputs=[g.rgba(s) for s,_ in clip('strokes',2,.5,n=4)]
    for factor in (1.125,1.25,1.75,2.,2.625,3.):
        out=(int(w*factor),int(h*factor))
        def sequence(turn,mode):
            g.programs[g.EXT]=rotated if turn else current
            dst=out[::-1] if turn else out
            rect=(0,0,dst[0]/out[0],dst[1]/out[1])
            with g.History(dst) as hist:
                return np.stack([g.draw(s,dst,1,g.EXT,rect=rect,unorm=True,history=hist,
                                       restore=1,multi=mode[0],ai=mode[1])[...,0]*255 for s in inputs])
        try:
            before=sequence(False,modes[0])
            before_rotated=sequence(True,modes[0])
            prior=g.rms(np.rot90(before,-1,axes=(1,2))-before_rotated)
            for mode in (modes[1],modes[3]):
                actual=sequence(False,mode)
                rotated_img=sequence(True,mode)
                err=g.rms(np.rot90(actual,-1,axes=(1,2))-rotated_img)
                print('Scale %g AI=%s, 90 degree transform RMS %.4f -> %.4f'%(factor,mode[1],prior,err))
                # The baseline includes pixel-locked dither and sampler rounding.
                assert err<.65 and err<prior+.15
                assert np.array_equal(actual,before)==(factor<1.25)
                assert np.array_equal(rotated_img,before_rotated)==(factor<1.25)
        finally:
            g.programs[g.EXT]=current
    print('PASS fractional scale gate and rotated history')


rotated_and_fractional()
