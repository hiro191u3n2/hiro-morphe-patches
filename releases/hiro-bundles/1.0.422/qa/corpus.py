#!/usr/bin/env python3
"""Fixed speech/noise fixtures and delay-aware metrics for streaming microphone enhancement."""
import argparse
import hashlib
import io
import json
import math
from pathlib import Path
import subprocess
import tarfile
import zipfile

import numpy as np
from scipy import signal

ROOT = Path(__file__).resolve().parent
DATA = ROOT / "data"
JA_URL = "https://github.com/kaiidams/Kokoro-Speech-Dataset/releases/download/1.3/kokoro-speech-v1_3-sample-flac.zip"
JA = "wavs/eijitsu-syohin-by-soseki-natsume-00066.flac"
EN_URL = "https://openslr.trmal.net/resources/12/test-clean.tar.gz"
EN = "LibriSpeech/test-clean/6930/75918/6930-75918-0000.flac"
EPS = 1e-12


def sample(archive, url, member, expected, limit=None):
    path = ROOT / archive
    if not path.exists():
        args = ["curl", "-fsSL", "--retry", "2", "--max-time", "90"]
        if limit:
            args += ["--range", f"0-{limit-1}"]
        subprocess.run([*args, url, "-o", str(path)], check=True)
    if archive.endswith("zip"):
        with zipfile.ZipFile(path) as z:
            source = z.read(member)
    else:
        with tarfile.open(path, mode="r|gz") as t:
            for entry in t:
                if entry.name == member:
                    source = t.extractfile(entry).read()
                    break
            else:
                raise ValueError(f"Missing {member}")
    if hashlib.sha256(source).hexdigest() != expected:
        raise ValueError(f"Changed reference source {member}")
    decoded = subprocess.run(
        ["ffmpeg", "-nostdin", "-loglevel", "error", "-i", "pipe:0", "-ac", "1",
         "-ar", "48000", "-f", "s16le", "pipe:1"],
        input=source, stdout=subprocess.PIPE, check=True).stdout
    return np.frombuffer(decoded, dtype="<i2").astype(float) / 32768.


def rms(x):
    return math.sqrt(np.mean(x * x))


def amp_db(x):
    return 20 * math.log10(max(float(x), EPS))


def scale(x, target):
    return x * (target / max(rms(x), EPS))


def frames(x, rate):
    hop = rate // 50
    return np.repeat(np.sqrt(np.mean(x.reshape(-1, hop)**2, axis=1)), hop)


def trim_normalize(y, rate):
    stop = np.flatnonzero(np.abs(y) >= max(np.max(np.abs(y))*.03, .003))
    if len(stop) == 0:
        raise ValueError("Empty utterance")
    y = y[max(0, stop[0]-rate//30):min(len(y), stop[-1]+rate//30)]
    y = y[:rate * 6].copy()
    # Fade only file boundaries, including a possible maximum-duration cutoff.
    n = min(rate//100, len(y)//2)
    y[:n] *= np.linspace(0, 1, n)
    y[-n:] *= np.linspace(1, 0, n)
    y = np.pad(y, (0, -len(y) % (rate//50)))
    gate = frames(y, rate) > .05 * np.max(frames(y, rate))
    return y * (.066 / rms(y[gate]))


def prepare():
    rate = 48000
    ja = trim_normalize(sample("ja-samples.zip", JA_URL, JA, "ef0f28657c948649c11966579e96b0f4396c88c8d9c71560ef5af4b9f3f76f11"), rate)
    en = trim_normalize(sample("sample2.tar.gz", EN_URL, EN, "9ce35224156f071ab58eb7feb8a5ceae600f6f9f353da2a6cbf797b6b1ac8a23", 1500001), rate)
    clean = np.r_[np.zeros(rate*2), ja, np.zeros(rate*2), en, np.zeros(rate*2)]
    pauses = [(0.50, 1.8), (2+len(ja)/rate+.35, 2+len(ja)/rate+1.8),
              (len(clean)/rate-1.65, len(clean)/rate-.2)]
    t = np.arange(len(clean)) / rate
    random = np.random.default_rng(6120203)
    air = signal.sosfilt(signal.butter(2, [80, 2500], fs=rate, btype="bandpass", output="sos"), random.normal(size=len(t)))
    fan = .68*scale(air,1)+.30*np.sin(2*np.pi*110*t)+.20*np.sin(2*np.pi*220*t)
    fan *= 1+.12*np.sin(2*np.pi*.48*t)
    keys = np.zeros(len(t))
    for mark in np.arange(.13, t[-1]-.14, .20) + random.uniform(-.07,.07, len(np.arange(.13,t[-1]-.14,.20))):
        start = int(mark*rate)
        duration = random.integers(rate//50, rate//14)
        tau = np.arange(duration)/rate
        burst = signal.sosfilt(signal.butter(2, [600, 6500], fs=rate,btype="bandpass",output="sos"), random.normal(size=duration))
        body = signal.sosfilt(signal.butter(2, [300,1300], fs=rate,btype="bandpass",output="sos"), random.normal(size=duration))
        impact = (1-np.exp(-tau/.0006))*(np.exp(-tau/.006)*burst + .26*np.exp(-tau/.020)*body)
        keys[start:start+duration] += random.uniform(.6,1.0)*impact
    # Add a slight ambient floor to the transient condition.
    keys += .04*scale(air,rms(keys))
    gate = frames(clean,rate) > np.max(frames(clean,rate))*.05
    cases={"clean":(np.zeros(len(t)),0),"fan5":(fan,5),"keys5":(keys,5),
           "combined0":(scale(fan,1)+scale(keys,.65),0)}
    DATA.mkdir(exist_ok=True)
    rows=[]
    for name,(noise,snr) in cases.items():
        noise = noise * (rms(clean[gate])/(max(rms(noise[gate]),EPS)*10**(snr/20)))
        mix=clean+noise
        headroom=.9/max(np.max(abs(mix)),np.max(abs(clean)),.9)
        for output_rate in (16000,48000):
            def make(x):
                y=x*headroom
                if output_rate!=rate:y=signal.resample_poly(y,1,3)
                assert np.max(abs(y))<1
                return np.round(y*32767).astype("<i2").tobytes()
            stem=f"{output_rate}-{name}"
            (DATA/(stem+".pcm")).write_bytes(make(mix))
            (DATA/(stem+".clean")).write_bytes(make(clean))
            rows.append(dict(stem=stem,rate=output_rate,condition=name,score_pauses_sec=pauses))
    (DATA/"index.json").write_text(json.dumps(rows,indent=2)+"\n")


def read(path):
    return np.fromfile(path,dtype="<i2").astype(np.float64) / 32768.


def delay(clean,out,rate):
    # Full positive and negative lags for diagnostics; unnormalized correlation suffices
    # because the first and last 250 ms of the reference are zero in every case.
    lim=rate//4
    c=signal.correlate(out,clean,mode="full",method="fft")
    centre=len(clean)-1
    return int(np.argmax(c[centre-lim:centre+lim+1])-lim)


def sisdr(clean,out,mask):
    c=clean[mask]; y=out[mask]; c=c-c.mean(); y=y-y.mean()
    scale=np.sum(c*y)/(np.sum(c*c)+EPS)
    return amp_db(rms(c*scale)/(rms(y-c*scale)+EPS))


def score(folder):
    result=[]
    for row in json.loads((DATA/"index.json").read_text()):
        name=row["stem"];rate=row["rate"]
        clean=read(DATA/(name+".clean"));mix=read(DATA/(name+".pcm"))
        output=read(folder/(name+".pcm"))
        if len(output)!=len(mix):
            raise ValueError(f"{name}: sample count changed ({len(mix)} -> {len(output)})")
        lag=delay(clean,output,rate)
        aligned=np.zeros(len(mix))
        if lag>=0:aligned[:len(mix)-lag]=output[lag:]
        else:aligned[-lag:]=output[:len(mix)+lag]
        speech=frames(clean,rate)>.05*np.max(frames(clean,rate))
        pause=np.zeros(len(mix),bool)
        for start,stop in row["score_pauses_sec"]: pause[int(rate*start):int(rate*stop)]=True
        stats={"case":name,"samples":len(mix),"delay_ms":round(1000*lag/rate,2),
               "active_output_vs_clean_db":round(amp_db(rms(aligned[speech])/rms(clean[speech])),2),
               "active_clean_projection_db":round(amp_db(np.dot(aligned[speech],clean[speech])/np.dot(clean[speech],clean[speech])),2),
               "saturated_samples":int(np.count_nonzero(abs(output)>=32767/32768))}
        if row["condition"]!="clean":
            stats["silence_noise_reduction_db"]=round(amp_db(rms(mix[pause])/(rms(aligned[pause])+EPS)),2)
            stats["speech_si_sdr_improvement_db"]=round(sisdr(clean,aligned,speech)-sisdr(clean,mix,speech),2)
        else:stats["clean_si_sdr_db"]=round(sisdr(clean,aligned,speech),2)
        result.append(stats)
    print(json.dumps(result,indent=2))


if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("action",choices=["prepare","score"])
    parser.add_argument("folder",nargs="?",type=Path)
    args=parser.parse_args()
    if args.action=="prepare":prepare()
    else:score(args.folder or DATA)
