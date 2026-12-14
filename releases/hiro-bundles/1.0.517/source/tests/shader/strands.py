"""From source/, run python3 tests/shader/strands.py /path/to/511/QualityShader.java.
Measure oriented, fine periodic patterns with analytical pre-blur references.
The reported RMS values use a fixed optical blur and no video compression.
"""
import json
from pathlib import Path
import re
import sys
import numpy as np

if len(sys.argv)!=2:
    raise SystemExit(__doc__)
reference=Path(sys.argv.pop())
sys.dont_write_bytecode=True
import check_shader as g

current=g.programs[g.EXT]
prior=g.program(''.join(json.loads(k) for k in re.findall(
    r'^\s*(".*")\s*[+;]\s*$',reference.read_text(),re.M)))
h,w=36,48
count=36

def chart(scale,blur):
    # Six angles, three periods, two phases. A Gaussian blur attenuates
    # each harmonic analytically before input quantization.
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
for scale in (2,3):
    def render(program,mode):
        g.programs[g.EXT]=program
        values=g.draw(source,(w*scale,h*count*scale),1.,g.EXT,boost=mode,
                        ai=True,multi=True,unorm=True,restore=1.)[...,0]*255.
        return values.reshape(count,h*scale,w*scale)
    interior=np.s_[:,6*scale:-6*scale,6*scale:-6*scale]
    target=chart(scale,0.)[interior]
    assert np.array_equal(render(current,0),render(prior,0))
    for mode in (1,2):
        before,after=[render(p,mode)[interior] for p in (prior,current)]
        rmse=[g.rms(v-target) for v in (before,after)]
        ratio=rmse[1]/rmse[0]
        print(scale,mode,'line RMS error',np.round(rmse,3),
              'change %.1f%%'%((ratio-1)*100))
        assert ratio<.99
        assert abs(after.mean()-target.mean())<.5
print('PASS oriented line reconstruction')
