"""Measure band balance in voiced windows, residual noise in gaps, and peak behavior.
Requires Python 3, numpy, scipy, and ffmpeg with the flite filter. Synthetic audio only.
"""
from pathlib import Path
import sys,json,subprocess
from itertools import product
import numpy as np
from scipy import signal

rates=(16000,48000)
words={"slt":"Six small ships sailed across the sea.", "rms":"Say the name of the station again please."}
noises=("clean","hiss","fan")
root=Path("fixtures")
def db(x):
    return 20*np.log10(np.maximum(x,1e-12))
def rms(x):
    return np.sqrt(np.mean(x*x))
def save(name,x):
    assert np.max(np.abs(x))<=32767
    np.rint(x).astype("<i2").tofile(root/name)
def generate():
    rng=np.random.default_rng(146596)
    for rate in rates:
        for voice,phrase in words.items():
            raw=subprocess.check_output(["ffmpeg","-v","error","-f","lavfi","-i",f"flite=text='{phrase}':voice={voice}","-ar",str(rate),"-ac","1","-f","s16le","-"])
            speech=np.frombuffer(raw,"<i2").astype(float)
            speech*=min(3600/rms(speech),18500/max(abs(speech)))
            dry=np.pad(speech,(rate//2,rate))
            t=np.arange(len(dry))/rate
            for noise in noises:
                if noise=="clean":
                    x=dry
                else:
                    n=rng.standard_normal(len(dry))
                    if noise=="fan":
                        fan=signal.sosfilt(signal.butter(3,440,fs=rate,output="sos"),n)
                        n=fan/rms(fan)+np.sin(2*np.pi*t*120)+.42*np.sin(2*np.pi*t*240)
                    x=dry+n/rms(n)*rms(speech)*10**(-12/20)
                save(f"{rate}_{voice}_{noise}.pcm",x)
        t=np.arange(rate)/rate
        h=signal.sosfilt(signal.butter(6,(4900,6900),"bandpass",fs=rate,output="sos"),rng.standard_normal(rate))
        save(f"{rate}_probe_sibilance.pcm",h/rms(h)*3400)
        save(f"{rate}_probe_stress.pcm",np.sign(np.cos(2*np.pi*t*320))*32766)
        save(f"{rate}_probe_harmonic.pcm",np.sin(2*np.pi*t*2270)*5000)
def get(name,label=None):
    file=root/name if label is None else Path("new")/(name+"."+label)
    return np.fromfile(file,"<i2").astype(float)
def measure(y,clean,rate):
    assert len(clean)==len(y)
    corr=signal.correlate(y,clean,method="fft")[len(y)-1:len(y)-1+int(.040*rate)]
    offset=int(np.argmax(corr))
    # Select 32 ms windows by the *same* clean input, then time-align each output.
    width=int(.032*rate)
    frames=lambda data: np.lib.stride_tricks.sliding_window_view(data[:len(clean)-rate//2],width)[::width//2]
    gate=np.mean(frames(clean)**2,axis=1)>500**2
    active=frames(y[offset:])[gate]
    power=np.mean(abs(np.fft.rfft(active*np.hanning(width),axis=1))**2,axis=0)
    hz=np.fft.rfftfreq(width,1/rate)
    def band(lo,hi):
        return np.sqrt(power[(hz>=lo)&(hz<hi)].sum())
    return dict(balance_db=db(band(1500,3500)/band(200,500)),active_dbfs=db(rms(active)/32768),
        gap_dbfs=db(max(.5,rms(y[-rate*3//5:-rate//10]))/32768),offset=offset,peak=int(max(abs(y))),
        full_scale=int(np.count_nonzero(abs(y)>=32767)))
def avg(v):return round(float(np.mean(v)),3)
def compare():
    data=[]
    old=list(Path("old").glob("*.pcm.*"))
    expected=len(list(root.glob("*.pcm")))*8
    assert len(old)==expected
    for p in old:
        y=np.fromfile(Path("new")/p.name,"<i2").astype(float)
        assert p.stat().st_size==len(y)*2 and np.max(abs(y))<32767,p
        if "probe" in p.name: assert p.read_bytes()==(Path("new")/p.name).read_bytes(),p
    for rate,voice,noise,side in product(rates,words,noises,("rx","tx")):
        name=f"{rate}_{voice}_{noise}.pcm"
        clean=get(f"{rate}_{voice}_clean.pcm")
        modes={"off":get(name),"previous":np.fromfile(Path("old")/(name+"."+side+"4"),"<i2").astype(float),"maximum":get(name,side+"4")}
        row=dict(rate=rate,voice=voice,noise=noise,side=side)
        row.update({key:measure(y,clean,rate) for key,y in modes.items()})
        data.append(row)
    def delta(rows,stat,baseline):
        return avg([r["maximum"][stat]-r[baseline][stat] for r in rows])
    summary={"output_pairs":len(old),"unchanged_non_ai_probes":sum("probe" in p.name for p in old),"speech_cases":len(data),"summary":{}}
    for side in ("rx","tx"):
        rows=[r for r in data if r["side"]==side]
        desc={}
        for noise in noises:
            matched=[r for r in rows if r["noise"]==noise]
            desc[noise]={f"vs_{ref}":{key:delta(matched,key,ref) for key in (["balance_db","active_dbfs"] if noise=="clean" else ["balance_db","active_dbfs","gap_dbfs"])} for ref in ("off","previous")}
        desc["full_scale_count"]=sum(r["maximum"]["full_scale"] for r in rows)
        desc["peak"]=max(r["maximum"]["peak"] for r in rows)
        summary["summary"][side]=desc
    summary["largest_offset_difference_samples"]=max(abs(r["maximum"]["offset"]-r["previous"]["offset"]) for r in data)
    assert summary["largest_offset_difference_samples"]<=2
    probes=[]
    for rate,side in product(rates,("rx","tx")):
        def probe(kind,label=None):
            return get(f"{rate}_probe_{kind}.pcm",label)[rate//2:]
        def harmonic(y):
            return 2*abs(np.fft.rfft(y)[2270])/len(y)
        label=side+"4"
        sibilance=db(rms(probe("sibilance",label))/rms(probe("sibilance")))
        stress=probe("stress",label)
        test=dict(rate=rate,side=side,sibilance_db=round(float(sibilance),3),stress_peak=int(max(abs(stress))),
            stress_full_scale=int(np.count_nonzero(abs(stress)>=32767)),harmonic_4540_amplitude=round(float(harmonic(probe("harmonic",label))),2))
        probes.append(test)
    summary["dsp_only"]=probes
    Path("results.json").write_text(json.dumps(data,indent=2)+"\n")
    Path("summary.json").write_text(json.dumps(summary,indent=2)+"\n")
    print(json.dumps(summary,indent=2))
    for p in probes:
        assert p["stress_full_scale"]==0 and p["sibilance_db"]<0
        if p["side"]=="rx":assert p["harmonic_4540_amplitude"]>5
    for side in ("rx","tx"):
        assert summary["summary"][side]["full_scale_count"]==0
        assert summary["summary"][side]["clean"]["vs_off"]["balance_db"]>0
        for noise in ("hiss","fan"):
            assert summary["summary"][side][noise]["vs_off"]["gap_dbfs"]<0
if __name__=="__main__":
    if sys.argv[1]=="generate":generate()
    elif sys.argv[1]=="measure":compare()
    else:raise ValueError(sys.argv[1])
