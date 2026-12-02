"""Check the Java RNNoise gains and filter against Xiph v0.1 with local audio fixtures.

Requires gcc, ffmpeg, java, javac and numpy. Audio stays in the temporary directory.
Fetch the upstream tag cdf196b1e9de2f8ff1003328ebf9a4316477429d beforehand.
"""
import argparse
import ctypes
import hashlib
import json
from pathlib import Path
import subprocess
import tempfile

import numpy as np

parser = argparse.ArgumentParser()
parser.add_argument('--upstream', type=Path, required=True)
parser.add_argument('--runtime', type=Path, required=True)
parser.add_argument('--speech', type=Path, required=True)
parser.add_argument('--noise', type=Path, nargs='+', required=True)
args = parser.parse_args()
qa = Path(__file__).resolve().parent
commit = subprocess.check_output(['git','-C',args.upstream,'rev-parse','HEAD'],text=True).strip()
if commit != 'cdf196b1e9de2f8ff1003328ebf9a4316477429d':
    raise ValueError('Supply the official RNNoise v0.1 source tree')

def audio(path):
    raw = subprocess.check_output(['ffmpeg','-v','error','-i',path,'-ar','48000','-ac','1','-f','f32le','pipe:1'])
    return np.frombuffer(raw,dtype='<f4')

def energy(x):
    return float(np.mean(x.astype(np.float64)**2))

def ratio(a,b):
    return float(10*np.log10(max(a,1e-15)/max(b,1e-15)))

def si_sdr(ref,est):
    ref=ref.astype(np.float64)
    scale=np.dot(ref,est)/np.dot(ref,ref)
    return ratio(energy(scale*ref), energy(scale*ref-est))

with tempfile.TemporaryDirectory() as temp:
    w=Path(temp)
    compiled = w/'classes'
    compiled.mkdir()
    subprocess.run(['javac','--release','11','-d',compiled,*sorted(args.runtime.glob('Rn*.java')),qa/'Runner.java'],check=True)
    sr=args.upstream/'src'
    modules=['denoise','kiss_fft','pitch','celt_lpc','rnn','rnn_data']
    image=w/'libreference.so'
    subprocess.run(['gcc','-O2','-fPIC','-shared','-I'+str(args.upstream/'include'),
                    *[sr/(n+'.c') for n in modules],'-lm','-o',image],check=True)
    lib=ctypes.CDLL(str(image)); ptr=ctypes.POINTER(ctypes.c_float)
    lib.rnnoise_create.restype=ctypes.c_void_p
    lib.rnnoise_process_frame.argtypes=[ctypes.c_void_p,ptr,ptr]
    lib.rnnoise_process_frame.restype=ctypes.c_float
    lib.rnnoise_destroy.argtypes=[ctypes.c_void_p]
    voice=audio(args.speech)
    voice=voice[:len(voice)//480*480]
    voice=voice*3000/np.sqrt(energy(voice))
    pre=480*250
    ref=np.concatenate([np.zeros(pre,'f4'),voice,np.zeros(480*50,'f4')])
    for path in args.noise:
        noise=np.resize(audio(path),len(ref))
        # Scale noise to equal RMS with clean speech during the mixed section.
        noise=noise*3000/np.sqrt(energy(noise[pre:pre+len(voice)]))
        mixed=(noise+ref).astype('<f4')
        # Preserve PCM16 representability while maintaining the input SNR.
        scale=min(1,31000/np.max(np.abs(mixed)))
        mixed*=scale
        mixed.tofile(w/'input.f32')
        expected=mixed.copy()
        state=lib.rnnoise_create()
        try:
            for frame in expected.reshape(-1,480):
                data=frame.ctypes.data_as(ptr)
                lib.rnnoise_process_frame(state,data,data)
        finally:
            lib.rnnoise_destroy(state)
        bench=subprocess.check_output(['java','-cp',compiled,'app.zipper.knot.Runner',w/'input.f32',w/'out.f32'],text=True)
        result=np.fromfile(w/'out.f32','<f4')
        corr=float(np.corrcoef(result,expected)[0,1])
        err=ratio(energy(expected-result),energy(expected))
        if corr < 0.9999 or err > -35:
            raise AssertionError(f'{path}: inadequate parity vs original: {corr}, {err}')
        clean=ref[pre:pre+len(voice)]*scale
        spoken=slice(pre,pre+len(voice))
        delayed=slice(pre+480,pre+len(voice)+480)
        noise_section=slice(48000,pre-480)
        print(json.dumps(dict(speech_sha256=hashlib.sha256(args.speech.read_bytes()).hexdigest(),
                              noise_fixture=path.name,noise_sha256=hashlib.sha256(path.read_bytes()).hexdigest(),
                              samples=len(mixed),reference_correlation=corr,relative_error_db=err,
                              background_reduction_db=ratio(energy(mixed[noise_section]),energy(result[noise_section])),
                              input_si_sdr_db=si_sdr(clean,mixed[spoken]),processed_si_sdr_db=si_sdr(clean,result[delayed]),
                              reference_max_abs_pcm=float(np.max(np.abs(expected-result))),benchmark=bench.strip()),ensure_ascii=False))
