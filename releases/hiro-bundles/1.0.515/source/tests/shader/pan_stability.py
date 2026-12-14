"""Run from source with the v1.0.512 QualityShader.java path as argument.
Use the existing H.264 panning test with a separate, fixed reference.
"""
from importlib.util import find_spec
from pathlib import Path
import sys
import numpy as np

sys.dont_write_bytecode=True
from texture import diagonal, old, new, footage, stats

reference=diagonal(old)
measured=diagonal(new)
print('Slant position RMS',reference,measured)
assert np.all(measured<=reference+.0001)
folder=Path(find_spec('sklearn').origin).parent/'datasets/images'
for photo in ('china.jpg','flower.jpg'):
    for crf in (27,34):
        frames=footage(folder/photo,crf)
        for tier in (0,1):
            prev,now=[stats(program,frames,tier) for program in (old,new)]
            print(photo,crf,tier,'adjacent contrast and registered MAE',
                  prev.round(4),now.round(4),'percent change',np.round(100*(now/prev-1),2))
            if tier:
                # 1.0.513 changes reduced rendering. Require the same sharpness
                # floor and a cap on extra flicker alongside lite_strands.py.
                assert now[0]>=.99*prev[0] and now[1]<1.02*prev[1]
            else:
                assert now[0]>=.99*prev[0] and now[1]<.98*prev[1]
print('PASS panning texture and stability')
