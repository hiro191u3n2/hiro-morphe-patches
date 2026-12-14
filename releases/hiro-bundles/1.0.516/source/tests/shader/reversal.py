#!/usr/bin/env python3
"""Run python3 tests/shader/reversal.py old/QualityShader.java new/QualityShader.java.
Use 1.0.514 as old. Optionally append the 1.0.515 shader for a second comparison.
The original gates always run against the original reference.
Needs check_shader.py, FFmpeg/libx264, scikit-learn sample photos, SciPy and Pillow.
The camera moves by odd and even output-pixel steps, reverses, then stops.
Measure detail against the uncompressed full-resolution crops and flicker
after exact registration. Absolute contrast alone would reward added noise.
"""
from contextlib import ExitStack
from importlib.util import find_spec
import json
from pathlib import Path
import re
import subprocess
import sys
import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter

previous=Path(sys.argv.pop()) if len(sys.argv)==4 else None
if len(sys.argv)!=3:
    raise SystemExit(__doc__)
import check_shader as g

def compile_shader(path):
    parts=re.findall(r'^\s*(".*")\s*[+;]\s*$',Path(path).read_text(),re.M)
    return g.program(''.join(json.loads(k) for k in parts))

programs=[g.programs[g.EXT],compile_shader(sys.argv[2])]
prior=compile_shader(previous) if previous else None
size=(256,160)
pos=[(0,0),(1,0),(2,1),(4,2),(7,3),(9,4),(8,3),(6,2),(3,1),(1,0),(0,0),(0,0),(0,0)]
luma=np.array([.2126,.7152,.0722],dtype=np.float32)

def ff(data,*args):
    return subprocess.run(['ffmpeg','-nostdin','-v','error','-filter_threads','1',
        '-threads','1',*args,'pipe:1'],input=data,stdout=subprocess.PIPE,check=True).stdout

def photo(name,crf):
    folder=Path(find_spec('sklearn').origin).parent/'datasets/images'
    img=np.asarray(Image.open(folder/name).convert('RGB'))
    raw=np.stack([img[145+y:305+y,180+x:436+x] for x,y in pos])
    enc=ff(raw.tobytes(),'-f','rawvideo','-pix_fmt','rgb24','-s','256x160',
        '-i','pipe:0','-vf','gblur=sigma=1.15,scale=128:80:flags=bicubic',
        '-c:v','libx264','-threads','1','-pix_fmt','yuv420p','-crf',str(crf),'-f','h264')
    dec=ff(enc,'-i','pipe:0','-pix_fmt','rgba','-f','rawvideo')
    return np.frombuffer(dec,'u1').reshape(len(pos),80,128,4),raw@luma

def render(program,frames,tier):
    g.programs[g.EXT]=program
    out=[]
    with ExitStack() as stack:
        ring=[stack.enter_context(g.History(size)) for _ in range(4)]
        for t,src in enumerate(frames):
            prior=[ring[(t-1-j)%4] for j in range(min(4,t))] if tier==0 else []
            value=g.draw(src,size,1.,g.EXT,unorm=True,multi=True,ai=True,
                boost=2,restore=1. if tier==0 else .55,tier=tier,update=False,
                history=prior[0] if prior else None,past=prior[1:],
                save_to=ring[t%4] if tier==0 else None)
            out.append(255*(value[...,:3]@luma))
    return np.stack(out)

def register(frames):
    return np.stack([f[16-y:144-y,20-x:236-x] for f,(x,y) in zip(frames,pos)])

def band(a):
    return gaussian_filter(a,(0,.8,.8))-gaussian_filter(a,(0,2.2,2.2))

def metrics(out,ref):
    clean=register(ref)
    assert np.array_equal(clean[1:],clean[:-1])
    # Slope and cosine similarity to mid-high frequency detail in the original.
    a,b=register(band(out)),register(band(ref))
    gain=(a*b).mean()/(b*b).mean()
    similarity=(a*b).mean()/(g.rms(a)*g.rms(b))
    diff=np.abs(np.diff(register(out),axis=0))
    return np.array([gain,similarity,diff.mean(),np.percentile(diff,95)])

def report(label,changes):
    if not changes:
        return
    mean=np.mean(changes,axis=0)
    print('vs 515',label,'percent change',mean.round(3),flush=True)
    assert mean[0]>-2 and mean[1]>-.5 and mean[2]<1 and mean[3]<4

print('Maximum preset, 2x: band gain, similarity, registered MAE, P95')
for tier in (0,1):
    direct=[]
    for name in ('china.jpg','flower.jpg'):
        for crf in (24,31):
            frames,ref=photo(name,crf)
            old,new=[metrics(render(p,frames,tier),ref) for p in programs]
            if prior is not None:
                direct.append(100*(new/metrics(render(prior,frames,tier),ref)-1))
            print(tier,name,crf,old.round(5),new.round(5),'% change',
                  (100*(new/old-1)).round(2),flush=True)
            assert new[0]>=.97*old[0] and new[1]>=old[1]-.015
            assert new[2]<=1.08*old[2]+.05 and new[3]<=1.10*old[3]+.25
    report('reversal tier '+str(tier),direct)
    rng=np.random.default_rng(821)
    noise=[g.rgba(np.rint(rng.normal(125,2.5,(80,128)))) for t in pos]
    before,after=[np.std(render(p,noise,tier)[4:,8:-8,8:-8]) for p in programs]
    print(tier,'flat noise standard deviation',before,after)
    assert after<=before*1.05+.03
print('PASS camera reversal and flat noise bounds')
# At 2x, each pan below is half of a decoded pixel per frame. Keep the
# AVC inputs identical across renderers and measure only the common area.
for direction in ((1,0),(0,1),(1,1),(-1,1)):
    dx,dy=direction
    pos=[(dx*i,dy*i) for i in range(10)]
    changes=[]
    direct=[]
    for name in ('china.jpg','flower.jpg'):
        for crf in (24,31):
            frames,ref=photo(name,crf)
            old,new=[metrics(render(p,frames,0),ref) for p in programs]
            changes.append(100*(new/old-1))
            if prior is not None:
                direct.append(100*(new/metrics(render(prior,frames,0),ref)-1))
            assert new[0]>=.97*old[0] and new[1]>=old[1]-.015
            assert new[2]<=1.04*old[2]+.05 and new[3]<=1.06*old[3]+.25
    report(direction,direct)
    change=np.mean(changes,axis=0)
    print('Half-pixel pan',direction,'mean % change',change.round(3),flush=True)
    if dx*dy==0:
        assert change[2]<-4.
print('PASS half-pixel pans')
