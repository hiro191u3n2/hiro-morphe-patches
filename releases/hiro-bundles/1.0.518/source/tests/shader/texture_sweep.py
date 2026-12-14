"""From source, run python3 tests/shader/texture_sweep.py /path/to/515/QualityShader.java.
Measures faint detail across new contrasts, angles, blur levels and periods.
These parameters differ from the chart used to tune the shader.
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
    for period in (3.0,3.7,4.4):
        frequency=2*np.pi/period
        amplitude=contrast*np.exp(-.5*(blur*frequency)**2)
        for theta in np.arange(6)*np.pi/6+.21:
            t=frequency*(np.cos(theta)*x+np.sin(theta)*y)
            for phase in (.65,2.19):
                rows.append(128+amplitude*np.sin(t+phase))
    return np.stack(rows)


errors=[]
for blur in (.68, .84, 1.0):
 for contrast in (16.,22.,29.,36.):
  source=g.rgba(np.rint(np.vstack(chart(1,blur))))
  scale=2
  interior=np.s_[:,6*scale:-6*scale,6*scale:-6*scale]
  target=chart(scale,0.)[interior]
  values=[]
  for program in (prior,current):
    g.programs[g.EXT]=program
    z=g.draw(source,(w*scale,h*count*scale),1.,g.EXT,boost=2,ai=True,multi=True,unorm=True,restore=1.)[...,0]*255.
    values.append(g.rms(z.reshape(count,h*scale,w*scale)[interior]-target))
  errors.append(values[1]/values[0]-1)
  print(blur,contrast,values,round(100*errors[-1],2))
print('mean and worst change (%)',100*np.mean(errors),100*np.max(errors))
assert np.mean(errors)<-.03 and np.max(errors)<.02
