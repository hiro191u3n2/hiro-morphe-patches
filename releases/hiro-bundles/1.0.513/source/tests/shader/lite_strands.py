"""Run python3 tests/shader/lite_strands.py /path/to/1.0.512/source/quality/QualityShader.java.
Check low-contrast line fidelity at 1x, 2x and 3x, then estimate stability
on a small set of registered H.264 photo pans. Uses texture.py dependencies.
"""
from importlib.util import find_spec
from pathlib import Path
import sys
import numpy as np

sys.dont_write_bytecode=True
from texture import old, new, g, footage, stats

h,w=36,48
def chart(scale,blur):
    # Verify 36 patterns against analytically sharp targets with six
    # directions, three periods, two phases and known optical attenuation.
    rows=[]
    y,x=(np.indices((h*scale,w*scale))+.5)/scale
    for period in (3.2,4.,5.):
        frequency=2*np.pi/period
        amplitude=24*np.exp(-.5*(blur*frequency)**2)
        for theta in np.arange(6)*np.pi/6:
            t=frequency*(np.cos(theta)*x+np.sin(theta)*y)
            for phase in (.10,1.34):
                rows.append(128+amplitude*np.sin(t+phase))
    return np.stack(rows)

source=g.rgba(np.rint(np.vstack(chart(1,.79))))
for scale in (1,2,3):
    def draw(prog,boost):
        g.programs[g.EXT]=prog
        values=g.draw(source,(w*scale,h*36*scale),1.,g.EXT,boost=boost,
                      ai=True,multi=True,unorm=True,restore=.55,tier=1)[...,0]*255.
        return values.reshape(36,h*scale,w*scale)
    interior=np.s_[:,6*scale:-6*scale,6*scale:-6*scale]
    target=chart(scale,0.)[interior]
    assert np.array_equal(draw(new,0),draw(old,0))
    for mode in (1,2):
        before,after=[g.rms(draw(p,mode)[interior]-target) for p in (old,new)]
        print('Tier 1',scale,mode,'RMS',round(before,4),round(after,4),
              'change %.1f%%'%((after/before-1)*100))
        assert after<.99*before

folder=Path(find_spec('sklearn').origin).parent/'datasets/images'
for photo in ('china.jpg','flower.jpg'):
    for crf in (27,34):
        frames=footage(folder/photo,crf)
        prev,now=[stats(program,frames,1) for program in (old,new)]
        print(photo,crf,'adjacent contrast, registered MAE',prev.round(4),now.round(4),
              'percent change',np.round(100*(now/prev-1),2))
        assert now[0]>=.99*prev[0] and now[1]<1.04*prev[1]
print('PASS low-load spatial detail')
