#!/usr/bin/env python3
"""Measure the magnitude of the enhancements. Run with a 640 x 427 JPEG."""
import sys
import os
from pathlib import Path
from contextlib import ExitStack
import subprocess
import argparse
os.environ.setdefault('LP_NUM_THREADS','2')
os.environ.update(OPENBLAS_NUM_THREADS='1')
import numpy as np

sys.dont_write_bytecode=True
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('photo',type=Path)
photo=parser.parse_args().photo.resolve(strict=True)
sys.argv=sys.argv[:1]
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'shader'))
import check_shader as gl

def ffmpeg(args, data=None):
    cmd=['ffmpeg','-nostdin','-v','error','-threads','2','-filter_threads','2']
    return subprocess.run(cmd+args,input=data,stdout=subprocess.PIPE,check=True).stdout

def clip(crf):
    video=ffmpeg(['-loop','1','-framerate','30','-i',str(photo),
                  '-vf','transpose=1,crop=360:640:15+n*2:0','-frames:v','10',
                  '-vcodec','libx264','-crf',str(crf),'-pix_fmt','yuv420p','-f','h264','pipe:1'])
    raw=ffmpeg(['-i','pipe:0','-pix_fmt','rgba','-f','rawvideo','pipe:1'],video)
    return np.frombuffer(raw,'u1').reshape(10,640,360,4)

size=(1080,1920)
cases=[('base',False,0,1),('standard',True,0,1),('strong',True,1,4),('max',True,2,4)]

def render(frame,idx,config,ring):
    label,on,boost,depth=config
    active=[ring[(idx-j-1)%depth] for j in range(min(depth,idx))]
    rgb=gl.draw(frame,size,1.,gl.EXT,history=active[0] if idx else None,unorm=True,
                restore=1.,multi=on,ai=on,boost=boost,past=active[1:],
                save_to=ring[idx%depth],update=False)[:,:,:3]
    return (rgb@np.array([0.2126,0.7152,0.0722],np.float32))*255.

def measure(crf):
    metrics={}
    print('H.264 CRF',crf,flush=True)
    with ExitStack() as stack:
        rings=[[stack.enter_context(gl.History(size)) for _ in range(depth)]
               for label,on,boost,depth in cases]
        for idx,frame in enumerate(clip(crf)):
            luma={case[0]:render(frame,idx,case,ring) for case,ring in zip(cases,rings)}
            if idx==0:
                continue
            for ref in ('base','standard'):
                for mode in ('standard','strong','max'):
                    if mode==ref:
                        continue
                    delta=np.abs(luma[mode]-luma[ref])
                    metrics.setdefault((ref,mode),[]).append(
                        [delta.mean(),np.mean(delta<=1.001)*100,np.mean(delta>=3.999)*100])
    print('reference, output, mean absolute luma difference, % <= 1, % >= 4')
    for k,v in metrics.items():
        print(*k,np.mean(v,axis=0).round(4),flush=True)

if __name__=='__main__':
    measure(26)
    measure(35)
