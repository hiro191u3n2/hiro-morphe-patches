"""Compare small text against a clean reference at two output scales.
Run python3 tests/shader/small_type.py /path/to/512/QualityShader.java.
Requires DejaVu Sans, Pillow, SciPy and the check_shader Mesa fixture.
This measures reconstruction error on a synthetic chart, not OCR accuracy.
"""
from pathlib import Path
import sys, json, re
import numpy as np
from PIL import Image, ImageDraw, ImageFont
from scipy.ndimage import gaussian_filter
if len(sys.argv)!=2:
    raise SystemExit(__doc__)
prev=Path(sys.argv.pop())
sys.dont_write_bytecode=True
import check_shader as g
new=g.programs[g.EXT]
old=g.program(''.join(json.loads(k) for k in re.findall(
 r'^\s*(".*")\s*[+;]\s*$',prev.read_text(),re.M)))
w,h=184,104
canvas=Image.new('L',(6*w,6*h),0)
d=ImageDraw.Draw(canvas)
for i,sz in enumerate((11,14,17,21)):
    font=ImageFont.truetype('DejaVuSans.ttf',sz*6)
    d.text((48,6*(24*i+4)),'Xm 34 + A9 8GE',font=font,fill=255)
alpha=np.array(canvas,dtype=float)/255
def chart(scale,blur):
    a=gaussian_filter(alpha,6*blur)
    a=a.reshape(h*scale,6//scale,w*scale,6//scale).mean(axis=(1,3))
    return np.vstack([128+amp*a for amp in (-30,45,-85,110)])
print("Blur, scale, strength. RMS error, projection and background P99 in 8-bit codes")
for blur in (.63,1.,1.35):
    src=g.rgba(np.rint(chart(1,blur)))
    for scale in (2,3):
        target=chart(scale,0.)
        for boost in (1,2):
            def measure(p):
                g.programs[g.EXT]=p
                a=g.draw(src,(scale*w,scale*h*4),1.,g.EXT,unorm=True,boost=boost,ai=True,multi=True,restore=1.)[...,0]*255
                return np.array([g.rms(a-target),np.sum((a-128)*(target-128))/np.sum((target-128)**2),np.percentile(abs(a[target==128]-128),99)])
            b,c=[measure(p) for p in (old,new)]
            print(blur,scale,boost,b.round(4),c.round(4),((c/b-1)*100).round(2),flush=True)
            assert c[0]<b[0]*.99
            assert c[1]>b[1] and c[1]<1.
            assert c[2]<=b[2]+1.
print("PASS blurred text fidelity, projection and background")
