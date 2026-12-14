#!/usr/bin/env python3
"""Measure restoration on Mesa GLES using both external EGLImage and 2D samples.
Use python3 tests/shader/restore.py from the MX source folder. Optionally pass
--reference <prior QualityShader.java> to verify parity with restoration disabled.
All errors use 8-bit RGB codes. No hardware decoder or phone display is simulated.
"""
from pathlib import Path
import argparse
import json
import re
import sys
import numpy as np

sys.dont_write_bytecode = True
options = argparse.ArgumentParser()
options.add_argument('--reference',type=Path)
options.add_argument('--probe',action='store_true')
opts = options.parse_args()
sys.argv[:] = sys.argv[:1]
import check_shader as g

assert g.EXT in g.programs
if not opts.probe:
    assert g.uni(g.programs[g.EXT],b'uRestore') >= 0
ref = None
if opts.reference:
    parts = re.findall(r'^\s*(".*")\s*[+;]\s*$',opts.reference.read_text(),re.M)
    ref = g.program(''.join(json.loads(part) for part in parts))
def draw(src,scale,strength,tier=0,**kw):
    if src.ndim==2:
        src=g.rgba(src)
    h,w=src.shape[:2]
    out = (w*scale,h*scale)
    values=g.draw(src,out,1 if scale>1 else .35,g.EXT,unorm=True,tier=tier,restore=strength,**kw)
    return values*255

def metrics(scale,strength,tier):
    h,w=72,128
    y,x=np.indices((h,w))
    rng=np.random.default_rng(12917)
    ox,oy=np.meshgrid((np.arange(w*scale)+.5)/scale-.5,(np.arange(h*scale)+.5)/scale-.5)
    def gray(src):
        result=draw(src,scale,strength,tier)
        assert np.array_equal(result[...,0],result[...,1]) and np.array_equal(result[...,0],result[...,2])
        return result[...,0]
    m={}
    for mean in (26,128):
        n=np.rint(rng.normal(0,4,(h,w)))
        m['noise%d'%mean]=gray(n+mean).std()
    blocks=110+12*((x//8+y//8)%2)
    block=gray(blocks)
    m['blocks']=np.abs(np.diff(block,axis=1))[:,8*scale-1::8*scale].mean()
    for b in (4,8):
        ramp=gray(32+b*(x//8))
        m['bands%d'%b]=np.diff(ramp.mean(0))[8*scale-1::8*scale].mean()
    clean=np.where(x<w//2,40,192)
    out=gray(clean)
    mask=np.abs(x-(w-1)/2)<3
    jitter=[]
    for phase in (x,y,x+y):
        ripple=gray(clean+mask*6*((phase%2)*2-1))
        jitter.append(g.rms((ripple-out)[np.abs(ox-(w-1)/2)<4]))
    m['mosquito']=np.mean(jitter)
    for base,amplitude in ((31,15),(123,50)):
        soft=base+amplitude*np.tanh((x-w/2+.5)*.77)
        edge=gray(np.rint(soft))
        m['contrast%d'%base]=np.diff(edge.mean(0)).max()
        m['slope%d'%base]=g.rms(np.diff(edge,axis=1))
    for slope,width in ((.5,1.15),(1.,1.15),(.5,2.3),(1.,2.3)):
        errs=[]
        for f in np.arange(4)/4:
            def line(u,v): return 128+85*np.tanh((v-h/2-(u-w/2)*slope-f)*width)
            mask=(np.abs(oy-h/2-(ox-w/2)*slope-f)<3)&(oy>4)&(oy<h-5)
            diff=gray(np.rint(line(x,y)))-line(ox,oy)
            errs.append(g.rms(diff[mask]))
        m['diag%.1f/%g'%(slope,width)]=np.mean(errs)
    # An RGB edge where the R'-G' signal is smeared over four source pixels.
    code=np.where(x<w//2,76,176)
    smeared=np.clip((x-w/2+.5)/4+.5,0,1)
    rgb=np.stack((code+42-84*smeared,code-12+24*smeared,code,np.full_like(x,255)),axis=-1)
    color=draw(np.rint(rgb),scale,strength,tier)
    target=np.where(ox<(w-1)/2,54,-54)
    m['chroma']=g.rms((color[...,0]-color[...,1]-target)[np.abs(ox-(w-1)/2)<2.5])
    return m

def compare(scale,strength,tier):
    a,b=[metrics(scale,r,tier) for r in (0,strength)]
    print('Scale %dx tier %d strength %.2f'%(scale,tier,strength))
    print('  '+'  '.join('%s %.3f->%.3f'%(k,a[k],b[k]) for k in a),flush=True)
    if opts.probe: return
    # Compare within each renderer instead of locking in one GPU's rounding.
    for key in ('noise26','noise128'):
        assert b[key]<a[key]*.96,key
    assert b['blocks']<a['blocks']*.85
    assert b['bands4']<a['bands4'] and b['bands8']<=a['bands8']+.05
    assert b['chroma']<a['chroma']*.99
    assert b['contrast123']>a['contrast123']
    assert b['contrast31']>a['contrast31'] and b['slope31']>a['slope31']
    # Require better reconstruction for smooth diagonals, with a small
    # rounding tolerance for steep edges that already have strong contrast.
    for key in a:
        if key.startswith('diag'):
            assert b[key]<a[key]+(.08 if key.endswith('/2.3') else 0),key
    assert b['mosquito']<a['mosquito']

for scale in (2,3):
    for tier in (0,1):
        compare(scale,(.66 if scale==2 else 1.)*(1 if tier==0 else .55),tier)
if opts.probe: sys.exit(0)

def stability(kind):
    rng=np.random.default_rng(1455)
    texture=rng.integers(0,256,size=(48,64,4),dtype=np.uint8)
    for scale in (1,2,3):
        for tier in (0,1,2):
            args=((64*scale,48*scale),.35 if scale==1 else 1,kind)
            def render(src,level):
                return g.draw(src,*args,tier=tier,restore=level)
            before=render(texture,0)
            if ref is not None and kind==g.EXT:
                current=g.programs[kind]
                g.programs[kind]=ref
                try: original=render(texture,0)
                finally: g.programs[kind]=current
                assert g.maxabs(original-before)<3e-6
            filtered=render(texture,1)
            if tier==2:
                assert np.array_equal(before,filtered)
            base=g.draw(texture,args[0],None,kind)
            # No cross-channel overshoot, alpha changes, or gain beyond
            # the per-channel clamp in the spatial reconstruction pass.
            low,high=base.copy(),base.copy()
            for axis in (0,1):
                for sign in (-1,1):
                    n=base.shape[axis]
                    nb=np.take(base,(np.arange(n)+sign*scale).clip(0,n-1),axis=axis)
                    np.minimum(low,nb,out=low)
                    np.maximum(high,nb,out=high)
            assert np.isfinite(filtered).all()
            assert (filtered<=high+3e-6).all() and (filtered>=low-3e-6).all()
            assert g.maxabs(filtered[...,3]-base[...,3])==0
            assert g.maxabs(filtered-base)<.04401
            for color in ((0,0,0,255),(255,255,255,255),(219,33,122,98),(29,7,3,255)):
                solid=np.full_like(texture,color)
                assert g.maxabs(render(solid,1)-np.asarray(color)/255.)<3e-6
            step=g.rgba(np.broadcast_to(np.where(np.arange(64)<32,29,198),(48,64)))
            line=render(step,1)[...,0]*255
            assert line.min()>=28.999 and line.max()<=198.001
            assert np.diff(line,axis=1).min()>=-.001
            # Deterministic fixed dither on a repeated staircase.
            bands=g.rgba(np.broadcast_to(30+5*(np.arange(64)//8),(48,64)))
            assert np.array_equal(render(bands,1),render(bands,1))
    print('PASS', 'external EGLImage' if kind==g.EXT else '2D',
          'local RGB envelope, neutral solids, alpha, monotone step, deterministic noise, emergency bypass')

for kind in (g.T,g.EXT):
    stability(kind)
if opts.reference:
    print('PASS prior spatial program matches with uRestore disabled, 3 scales x 3 tiers')

# Different frames with identical underlying signal. History can lower temporal
# error only on a stable scene and must never contaminate a subsequent cut.
def sequence():
    scale=3
    rng=np.random.default_rng(454)
    with g.History((128*scale,72*scale)) as history:
        before,after=[],[]
        for _ in range(9):
            frame=np.rint(rng.normal(96,3,(72,128)))
            before.append(draw(frame,scale,1)[...,0])
            after.append(draw(frame,scale,1,history=history)[...,0])
        abrupt=rng.integers(176,200,(72,128))
        with_old=draw(abrupt,scale,1,history=history)
        assert np.array_equal(with_old,draw(abrupt,scale,1))
    # Look for trails at a vertical edge moving several pixels/frame.
    with g.History((128*scale,72*scale)) as history:
        for column in range(35,94,7):
            step=np.broadcast_to(np.where(np.arange(128)<column,28,181),(72,128))
            p=draw(step,scale,.66,history=history)
            assert np.array_equal(p,draw(step,scale,.66))
    a,b=[g.rms(np.diff(seq,axis=0)) for seq in (before,after)]
    print('Static-scene frame difference RMS %.3f->%.3f, cut and moving edge preserved'%(a,b))
    assert b<a*.93
sequence()

# Build an asymmetric scene, apply known perturbations at source resolution,
# then pass one frame through a real AVC codec. Decode in software to RGBA
# and exercise the actual external texture fragment program at full sizes.
def decode(src,crf):
    import subprocess
    h,w=src.shape
    cmd=['ffmpeg','-v','error','-threads','1','-filter_threads','1']
    encoded=subprocess.check_output(cmd+['-f','rawvideo','-pixel_format','gray','-video_size',f'{w}x{h}',
        '-i','pipe:0','-frames:v','1','-c:v','libx264','-pix_fmt','yuv420p','-preset','veryfast',
        '-crf',str(crf),'-threads','1','-f','h264','pipe:1'],input=src.tobytes())
    frame=subprocess.check_output(cmd+['-f','h264','-i','pipe:0','-frames:v','1','-f','rawvideo',
        '-pix_fmt','rgba','pipe:1'],input=encoded)
    return np.frombuffer(frame,np.uint8).reshape(h,w,4)

def actual_size(w,h,scale,r,crf):
    rng=np.random.default_rng(809)
    y,x=np.indices((h,w),dtype=np.float32)
    src=np.where(y<h/3,115,86+42*np.sin(.25*x+.038*y))
    src=np.where(y>=2*h/3,110+72*np.tanh(.87*(np.abs(x%88-44)-22+.3*(y%22))),src)
    src+=rng.normal(0,4,(h,w))
    src+=4.5*(2*((x//8+y//8)%2)-1)
    rgba=decode(np.uint8(np.rint(src)),crf)
    def measure(level):
        p=draw(rgba,scale,level)
        assert p.shape==(h*scale,w*scale,4) and np.all(p[...,3]==255)
        assert np.isfinite(p).all()
        t=p[8:h*scale//3-8,8:-8,0]
        detail=p[h*scale//3+8:2*h*scale//3-8,8:-8,0]
        return t.std(),detail.std(),p[::17,::19,0].copy()
    a,b=measure(0),measure(r)
    print('AVC %dx%d -> %dx%d CRF %d flat SD %.3f -> %.3f, sine SD %.3f -> %.3f'%
          (w,h,w*scale,h*scale,crf,a[0],b[0],a[1],b[1]))
    assert not np.array_equal(a[2],b[2])
    assert b[0]<=a[0]+.05 and .96*a[1]<b[1]<1.08*a[1]

for args in [(640,360,3,1.0,30),(640,360,3,1.0,24),(480,854,3,.90,30),(1280,720,2,.66,30)]:
    actual_size(*args)
