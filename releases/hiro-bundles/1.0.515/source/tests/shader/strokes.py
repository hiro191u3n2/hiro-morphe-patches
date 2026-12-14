"""Run python3 tests/shader/strokes.py /path/to/509/QualityShader.java.
Measure the exact external-texture program on curved strokes at 2x and 3x.
This is a contrast and registration test. It cannot estimate real perception.
"""
import json
from pathlib import Path
import re
import sys
import numpy as np

sys.dont_write_bytecode=True
reference=Path(sys.argv.pop())
import check_shader as g

current=g.programs[g.EXT]
prior=g.program(''.join(json.loads(k) for k in re.findall(
    r'^\s*(".*")\s*[+;]\s*$',reference.read_text(),re.M)))
h,w=64,52
y,x=np.indices((h,w))
rows=[]
centers=[]
for amp in (18,28,42):
    for sigma in (.65,1.10):
        for phase in (.0,.26,.52,.78):
            def center(pos,phase=phase):
                return 26+2.1*np.sin(.25*pos)+.15*(pos-32)+phase
            centers.append(center)
            d=x+.5-center(y+.5)
            rows.append(np.rint(162-amp*np.exp(-.5*(d/sigma)**2)))

def profile(program,scale,boost,tier):
    g.programs[g.EXT]=program
    values=g.draw(g.rgba(np.vstack(rows)),(w*scale,h*len(rows)*scale),
                  1.,g.EXT,boost=boost,ai=True,multi=True,unorm=True,
                  restore=.55 if tier else 1.,tier=tier)[...,0]*255.
    out=values.reshape(len(rows),h*scale,w*scale)[:,6*scale:-6*scale]
    contrast=162-out
    peak=contrast.max(axis=2)
    # Horizontal widths measured at half each scan line's own peak.
    width=(contrast>=peak[...,None]*.5).sum(axis=2)/scale
    # A contrast-weighted centroid estimates any lateral displacement.
    score=np.maximum(contrast,0.)
    pos=(np.arange(w*scale)+.5)/scale
    y=(np.arange(out.shape[1])+.5)/scale+6
    ideal=np.array([fn(y) for fn in centers])
    actual=(score@pos)/np.maximum(score.sum(axis=2),1e-6)
    jitter=g.rms(actual-ideal)
    return np.array([peak.mean(),width.mean(),jitter,-contrast.min()])

for scale in (2,3):
    for tier in (0,1):
        for mode in (1,2):
            a=profile(prior,scale,mode,tier)
            b=profile(current,scale,mode,tier)
            print(scale,tier,mode,'peak, width, center RMS, halo:',a.round(4),b.round(4),
                  'peak change %.1f%%'%((b[0]/a[0]-1)*100))
            assert b[0]>a[0]*1.04
            assert b[1]<a[1]
            assert b[2]<=a[2]+.003 and b[3]<=a[3]
print('PASS curved stroke contrast, width, registration and opposite halo')
