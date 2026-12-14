#!/usr/bin/env python3
"""Compare 509 and 508 on diagonal charts and in-memory AVC panning crops.

From source/: python3 tests/shader/texture.py /path/to/508/QualityShader.java
Requires ffmpeg/libx264, and either scikit-learn sample images or two 640x426+
photographs passed after the shader path. All synthetic clips stay in memory.
"""
import json
from pathlib import Path
import re
import subprocess
import sys
import numpy as np
sys.dont_write_bytecode=True
args=sys.argv[1:]
sys.argv=sys.argv[:1]
import check_shader as g

new=g.programs[g.EXT]
if not args:
    raise SystemExit(__doc__)
path=Path(args[0])
shader=''.join(json.loads(k) for k in re.findall(r'^\s*(".*")\s*[+;]\s*$',path.read_text(),re.M))
old=g.program(shader)

def diagonal(program):
    g.programs[g.EXT]=program
    # Hard slants with a range of principal directions and sampling phases.
    # Fit the zero crossing in each output row; report RMS displacement from
    # the known slant. Values are in decoded-pixel units.
    rows=[]
    yy,xx=np.indices((56,72))
    for slope in (.20,.36,.50,.66,.81):
        for phase in (.0,.33,.66):
            d=xx-35.5+slope*(yy-27.5)-phase
            rows.append(np.rint(128+75*np.tanh(d/.48)))
    h,w=rows[0].shape
    chart=g.rgba(np.vstack(rows))
    result=[]
    for scale in (2,3):
        a=g.draw(chart,(scale*w,scale*h*len(rows)),1.,g.EXT,boost=2,
                 multi=True,ai=True,unorm=True,restore=1.)[...,0]*255
        stack=a.reshape(len(rows),h*scale,w*scale)[:,6*scale:-6*scale,:]
        i=np.argmax(stack>=128,axis=-1)
        val=lambda n:np.take_along_axis(stack,n[...,None],axis=2)[...,0]
        mid=(i-.5+(128-val(i-1))/(val(i)-val(i-1)))/scale
        y=(np.arange(mid.shape[1])+.5)/scale+6
        expected=np.array([36-(y-28)*slope+phase for slope in (.20,.36,.50,.66,.81) for phase in (.0,.33,.66)])
        result.append(g.rms(mid-expected))
    return np.array(result)

def ff(args,data=None):
    cmd=['ffmpeg','-nostdin','-v','error','-threads','1','-filter_threads','1']+args
    return subprocess.run(cmd,input=data,stdout=subprocess.PIPE,check=True).stdout

def footage(path,crf):
    # Crop a real photo, pan one decoded pixel per frame, apply optical blur,
    # downsample and compress. Keep the same pixels for both shaders.
    enc=ff(['-loop','1','-framerate','30','-i',str(path),'-vf',
        'crop=288:384:135+n*2:20,gblur=sigma=1.35,scale=144:192:flags=bicubic',
        '-frames:v','8','-vcodec','libx264','-threads','1','-crf',str(crf),
        '-pix_fmt','yuv420p','-f','h264','pipe:1'])
    return np.frombuffer(ff(['-i','pipe:0','-pix_fmt','rgba',
            '-f','rawvideo','pipe:1'],enc),'u1').reshape(8,192,144,4)

def stats(program,frames,tier=0):
    g.programs[g.EXT]=program
    from contextlib import ExitStack
    output=[]
    with ExitStack() as stack:
        active=[stack.enter_context(g.History((288,384))) for _ in range(4)]
        for t,src in enumerate(frames):
            prior=[active[(t-1-j)%4] for j in range(min(4,t))] if not tier else []
            values=g.draw(src,(288,384),1.,g.EXT,history=prior[0] if prior else None,
                        past=prior[1:],update=False,save_to=None if tier else active[t%4],
                        multi=True,ai=True,boost=2,tier=tier,unorm=True,restore=1. if not tier else .55)
            output.append(255*(values[...,:3]@np.array([.2126,.7152,.0722],np.float32)))
    # The preceding crop moves by exactly two reconstructed pixels.
    out=np.stack(output)
    x=np.abs(np.diff(out[:,8:-8,8:-8],axis=2)).mean()
    y=np.abs(np.diff(out[:,8:-8,8:-8],axis=1)).mean()
    residual=out[1:,8:-8,8:-10]-out[:-1,8:-8,10:-8]
    return np.array([.5*(x+y),np.mean(np.abs(residual))])

if __name__=='__main__':
    orig,now=diagonal(old),diagonal(new)
    print('Slant crossing position RMS 2x/3x',orig,now)
    assert np.all(now<orig*.95)
    # A contrast increase can also increase absolute frame-to-frame
    # differences. Report both. The tolerances are for the bundled examples.
    cases=[]
    if len(args)>1:
        paths=[Path(i) for i in args[1:]]
    else:
        import importlib.util
        folder=Path(importlib.util.find_spec('sklearn').origin).parent/'datasets/images'
        paths=[folder/i for i in ('china.jpg','flower.jpg')]
    for path in paths:
        for crf in (27,34):
            frames=footage(path,crf)
            for tier in (0,1):
                before=stats(old,frames,tier)
                after=stats(new,frames,tier)
                print(path.name,crf,tier,'adjacent contrast, registered MAE',before.round(3),after.round(3),
                      'percent change',np.round(100*(after/np.maximum(before,1e-6)-1),1))
                if len(args)==1:
                    cases.append((before,after))
    for before,after in cases:
        assert after[0]>before[0] and after[1]-before[1]<.20
    print('PASS slant registration and encoded texture checks')
