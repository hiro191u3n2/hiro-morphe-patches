"""Exercise the full spatial path on Japanese glyphs and fractional scales.
Run python3 tests/shader/kana.py /path/to/514/QualityShader.java from source.
Requires fontconfig, Noto Sans CJK JP, Pillow, SciPy and the Mesa fixture.
Measures image error against clean glyphs, not legibility or OCR accuracy.
"""
from pathlib import Path
import json, re, subprocess, sys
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
path=subprocess.check_output(['fc-match','-f','%{file}','Noto Sans CJK JP'],text=True)
w,h=224,96
canvas=Image.new('L',(10*w,10*h),0)
d=ImageDraw.Draw(canvas)
for i,sz in enumerate((13,17,21)):
    font=ImageFont.truetype(path,sz*10)
    if font.getname()[0]!='Noto Sans CJK JP':
        raise RuntimeError('Requires Noto Sans CJK JP')
    d.text((64+i*3,10*(30*i+3)),'細い線の動きと髪型',font=font,fill=255)
alpha=np.array(canvas,dtype=float)/255
def chart(scale,blur):
    n=int(10/scale)
    a=gaussian_filter(alpha,10*blur)
    a=a.reshape(int(h*scale),n,int(w*scale),n).mean(axis=(1,3))
    return np.vstack([124+amp*a for amp in (-95,65)])
for blur in (.78,1.18):
    src=g.rgba(np.rint(chart(1,blur)))
    for scale in (1.25,2.,2.5):
        target=chart(scale,0.)
        for boost in (1,2):
            def measure(p):
                g.programs[g.EXT]=p
                a=g.draw(src,target.shape[::-1],1.,g.EXT,unorm=True,boost=boost,
                         ai=True,multi=True,restore=1.)[...,0]*255
                return g.rms(a-target)
            b,c=[measure(p) for p in (old,new)]
            print(blur,scale,boost,'RMS error %.4f -> %.4f (%+.2f%%)'%(b,c,100*(c/b-1)),flush=True)
            assert c<b
print('PASS Japanese stroke reconstruction')
