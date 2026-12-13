"""Offline only. Compare v0.2 on the exact .pcm inputs from neural_compare.py.
Pass absolute paths to libnew.so, fixture directory, compiled Java classes, and optional --stress.
See model-comparison.md for build instructions and results.
"""
from pathlib import Path
from tempfile import TemporaryDirectory
import ctypes as c, json, subprocess, sys
import numpy as np
from scipy import signal

lib=c.CDLL(sys.argv[1])
root=Path(sys.argv[2])
classes=Path(sys.argv[3]).resolve()
stress='--stress' in sys.argv[4:]
ptr=c.POINTER(c.c_float)
lib.rnnoise_create.argtypes=[c.c_void_p]
lib.rnnoise_create.restype=c.c_void_p
lib.rnnoise_destroy.argtypes=[c.c_void_p]
lib.rnnoise_destroy.restype=None
lib.rnnoise_process_frame.argtypes=[c.c_void_p,ptr,ptr]
lib.rnnoise_process_frame.restype=c.c_float
assert lib.rnnoise_get_frame_size()==480
# The rate adapters in both versions are the very same Java implementation.
converter="""
package app.zipper.knot;
import java.nio.*;
public class Convert {
  public static void main(String[] args) throws Exception {
    int n=Integer.parseInt(args[0]), m=Integer.parseInt(args[1]);
    MicNoiseFilter.RateConverter r=new MicNoiseFilter.RateConverter(n,m);
    float[] in=new float[n], out=new float[m];
    ByteBuffer x=ByteBuffer.allocate(n*4).order(ByteOrder.LITTLE_ENDIAN);
    ByteBuffer y=ByteBuffer.allocate(m*4).order(ByteOrder.LITTLE_ENDIAN);
    int count;
    while ((count=System.in.readNBytes(x.array(),0,4*n))!=0){
      if (count!=4*n) throw new AssertionError();
      x.asFloatBuffer().get(in);
      r.convert(in,out);
      y.asFloatBuffer().put(out);
      System.out.write(y.array());
    }
    System.out.flush();
  }
}
"""
def convert(x,n,m):
    if n==m: return x
    buf=subprocess.check_output(['java','-Xmx24m','-cp',str(classes)+':'+tmp,'app.zipper.knot.Convert',str(n),str(m)],input=x.astype('<f4').tobytes())
    return np.frombuffer(buf,dtype='<f4')
def process(x,rate):
    state=lib.rnnoise_create(None)
    assert state
    hop=rate//100
    y=convert(x.astype(np.float32),hop,480).reshape(-1,480)
    out=np.zeros(y.shape,dtype=np.float32)
    for i in range(len(y)):
        lib.rnnoise_process_frame(state,out[i].ctypes.data_as(ptr),y[i].ctypes.data_as(ptr))
    lib.rnnoise_destroy(state)
    # The Java call adapter emits the previously processed 10-ms frame.
    z=convert(out.ravel(),480,hop)
    assert np.isfinite(z).all() and len(z)==len(x)
    return np.clip(np.floor(np.r_[np.zeros(hop),z[:-hop]]+.5),-32768,32767)
def rms(x): return np.sqrt(np.mean(x*x)+1e-14)
def db(x): return 20*np.log10(x+1e-14)
def sisdr(x,y):
    target=x*np.mean(x*y)/np.mean(x*x)
    return db(rms(target)/rms(target-y))
def read(case,rate):
    return np.fromfile(root/(('stress' if stress else '')+case+str(rate)+'.pcm'),dtype='<i2').astype(float)
rows=[]
with TemporaryDirectory() as tmp:
    path=Path(tmp)/'Convert.java'
    path.write_text(converter)
    subprocess.run(['javac','-J-Xmx80m','-cp',str(classes),'-d',tmp,str(path)],check=True)
    for case in ['clean','fan','keys','mix']:
        for rate in [16000,48000]:
            src=read(case,rate)
            ref=read('clean',rate)
            out=process(src,rate)
            lag=signal.correlate(out,ref,method='fft').argmax()+1-len(src)
            v=np.roll(out,-lag)
            active=np.repeat(np.sqrt(np.mean(ref.reshape(-1,rate//50)**2,axis=1)),rate//50)>300
            gaps=np.r_[rate//3:rate*4//5,len(src)-rate*4//5:len(src)-rate//5]
            m={'case':case,'rate':rate,'delay_ms':round(lag*1000/rate,2),'voice_RMS_change_dB':round(db(rms(v[active])/rms(ref[active])),2)}
            if case=='clean':
                m['clean_SI_SDR_dB']=round(sisdr(ref[active],v[active]),2)
            else:
                # If PCM16 quantization yields digital silence, an exact reduction
                # cannot be inferred. Never turn a numerical epsilon into a dB claim.
                m['pause_reduction_dB']=round(db(rms(src[gaps])/rms(v[gaps])),2) if np.any(v[gaps]) else None
                m['speech_SI_SDR_improvement_dB']=round(sisdr(ref[active],v[active])-sisdr(ref[active],src[active]),2)
            rows.append(m)
print(json.dumps(rows,indent=2))
