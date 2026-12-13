"""Compare legacy vs adaptive RNNoise on speech samples without changing rate/length.
Usage: python3 neural_compare.py <compiled classes> <directory containing ja.wav and english.wav> [--stress]
ja.wav is https://github.com/r9y9/ttslearn/blob/master/ttslearn/_example_data/BASIC5000_0001.wav
english.wav is https://github.com/Uberi/speech_recognition/blob/master/examples/english.wav
--stress uses https://github.com/openai/whisper/blob/main/tests/jfk.flac instead of english.wav.
Do not redistribute the inputs. This test writes reference PCM and results only to the supplied directory.
"""
import numpy as np
import subprocess, hashlib, json, sys
from pathlib import Path
from scipy import signal
root=Path(sys.argv[2])
stress='--stress' in sys.argv[3:]
def read(name,expected):
    path=root/name
    assert hashlib.sha256(path.read_bytes()).hexdigest()==expected
    a=subprocess.check_output(['ffmpeg','-nostdin','-v','error','-i',str(path),'-ac','1','-ar','48000','-f','s16le','pipe:1'])
    x=np.frombuffer(a,dtype='<i2').astype(float)
    return x*1900/rms(x)
def rms(x): return np.sqrt(np.mean(x*x)+1e-14)
def db(x): return 20*np.log10(x+1e-14)
def sisdr(c,y):
    p=c*np.mean(c*y)/np.mean(c*c)
    return db(rms(p)/rms(p-y))
ja=read('ja.wav','11f13d4b52cecdb330cb3d87026a23d2c62fb4c91b0bb9c197319dbdb4f678ed')
if stress: en=read('jfk.flac','63a4b1e4c1dc655ac70961ffbf518acd249df237e5a0152faae9a4a836949715')
else: en=read('english.wav','a7c98ae0f53d5f4cd166483f807ebf9643a86e1e13da0c20b9d4f1c1f05a1d0a')
pause=np.zeros(48000)
x=np.r_[pause,ja,pause,en,pause]
x=np.pad(x,(0,-len(x)%960))
t=np.arange(len(x))/48000
rng=np.random.default_rng(3734 if stress else 79)
fan=signal.sosfilt(signal.butter(2,[185,2500] if stress else [90,2200],fs=48000,btype='bandpass',output='sos'),rng.normal(size=len(x)))
fan+=.13*np.sin(2*np.pi*120*t)
keys=signal.sosfilt(signal.butter(2,[580,4100] if stress else [450,5700],fs=48000,btype='bandpass',output='sos'),rng.normal(size=len(x)))
keys*=np.exp(-(t%0.31)/.018) if stress else np.exp(-(t%0.23)/.012)
rows=[]; args=[]
for case,noise in [('clean',x*0),('fan',fan),('keys',keys),('mix',fan/rms(fan)+keys/rms(keys))]:
    level=(1200 if case=='mix' else 800) if stress else (1600 if case=='mix' else 950)
    z=x+noise/rms(noise)*level
    for rate in (16000,48000):
        def sample(a):
            if rate==16000: a=signal.resample_poly(a,1,3)
            assert np.max(abs(a))<32767
            return np.round(a).astype('<i2')
        f=root/(('stress' if stress else '')+case+str(rate)+'.pcm')
        sample(z).tofile(f)
        rows.append((f,case,rate,sample(x).astype(float)))
        args.extend([str(f),str(rate)])
subprocess.run(['java','-cp',sys.argv[1],'app.zipper.knot.NeuralStream',*args],check=True)
results=[]
for path,case,rate,clean in rows:
    src=np.fromfile(path,dtype='<i2').astype(float)
    active=np.repeat(np.sqrt(np.mean(clean.reshape(-1,rate//50)**2,axis=1)),rate//50)>300
    gaps=np.r_[rate//3:rate*4//5, len(src)-rate*4//5:len(src)-rate//5]
    metrics={'case':case,'rate':rate}
    for suffix,label in [('.0','v0.1'),('.2','adaptive')]:
        out=np.fromfile(str(path)+suffix,dtype='<i2').astype(float)
        assert len(out)==len(src) and max(abs(out))<32767
        lag=signal.correlate(out,clean,method='fft').argmax()+1-len(src)
        assert abs(lag - (rate//50 + (24 if rate==16000 else 0))) <= 2,lag
        v=np.roll(out,-lag)
        m={'delay_ms':round(lag*1000/rate,2),'voice_RMS_change_dB':round(db(rms(v[active])/rms(clean[active])),2)}
        if case=='clean':
            m['clean_SI_SDR_dB']=round(sisdr(clean[active],v[active]),2)
            assert abs(m['voice_RMS_change_dB']) < 1.0
        else:
            m['pause_reduction_dB']=round(db(rms(src[gaps])/rms(v[gaps])),2)
            m['speech_SI_SDR_improvement_dB']=round(sisdr(clean[active],v[active])-sisdr(clean[active],src[active]),2)
            assert m['pause_reduction_dB']>0
            if not stress: assert m['speech_SI_SDR_improvement_dB']>0
        metrics[label]=m
    # Stress tests deliberately include difficult archival input where
    # unprocessed audio scores higher than either filter in some conditions.
    if stress and case!='clean':
        field='speech_SI_SDR_improvement_dB'
        assert metrics['adaptive'][field]>=metrics['v0.1'][field]
    results.append(metrics)
print(json.dumps(results,indent=2))
