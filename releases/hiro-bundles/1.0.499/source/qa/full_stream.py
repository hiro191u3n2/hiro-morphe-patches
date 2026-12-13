"""Run on the primary and stress .pcm files produced by neural_compare.py, after compiling FullStream.java."""
from pathlib import Path
import numpy as np,subprocess,sys,json
src=Path(sys.argv[2])
files=[src/(prefix+name+str(rate)+'.pcm') for prefix in ['', 'stress'] for name in ['clean','fan','keys','mix'] for rate in [16000,48000]]
subprocess.run(['java','-Xmx160m','-cp',sys.argv[1],'app.zipper.knot.FullStream',*map(str,files)],check=True)
rows=[]
for f in files:
    rate=16000 if '16000' in f.name else 48000
    label='stress' if 'stress' in f.name else ''
    clean=np.fromfile(src/(label+'clean'+str(rate)+'.pcm'),dtype='<i2').astype(float)
    y=np.fromfile(f,dtype='<i2').astype(float)
    mask=np.repeat(np.sqrt(np.mean(clean.reshape(-1,rate//50)**2,axis=1)),rate//50)>300
    for side in ['rx','tx']:
        out=np.fromfile(str(f)+'.'+side,dtype='<i2').astype(float)
        assert len(out)==len(y) and max(abs(out))<32767
        x=clean[mask]; raw=y[mask]; z=np.roll(out,-(rate//50+(24 if rate==16000 else 0)))[mask]
        def rms(a):return np.sqrt(np.mean(a*a)+1e-14)
        def score(x,y):
            p=x*np.mean(x*y)/np.mean(x*x)
            return 20*np.log10(rms(p)/rms(p-y))
        g=round(20*np.log10(rms(z)/rms(x)),2)
        incr=round(score(x,z)-(0 if 'clean' in f.name else score(x,raw)),2)
        rows.append(dict(signal=f.name,side=side,RMS_dB=g,peak=int(max(abs(out))),**{('SI_SDR_dB' if 'clean' in f.name else 'SI_SDR_improvement_dB'):incr}))
print(json.dumps(rows,indent=2))
