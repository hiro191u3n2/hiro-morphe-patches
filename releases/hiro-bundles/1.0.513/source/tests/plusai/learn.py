#!/usr/bin/env python3
"""Train and export compressed-input super-resolution. Local synthetic patterns only."""
import os
os.environ.update(OPENBLAS_NUM_THREADS='1', OMP_NUM_THREADS='1', MKL_NUM_THREADS='1')
import argparse
import numpy as np
from pathlib import Path
import subprocess
import sys

sys.dont_write_bytecode = True
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'superai'))
import train as base

def features(lr,x,y):
    data,c,prior=base.features(lr,x,y)
    def sample(i,j):
        u,v=i+1,j+1
        return ((1-x)*((1-y)*lr[:,v,u]+y*lr[:,v+1,u])+
                x*((1-y)*lr[:,v,u+1]+y*lr[:,v+1,u+1]))
    a=np.stack([sample(-1,-1)-c,sample(1,-1)-c],axis=1)
    b=np.stack([sample(1,1)-c,sample(-1,1)-c],axis=1)
    q=(lr[:,1,1]-lr[:,2,1]-lr[:,1,2]+lr[:,2,2])[:,None]
    extra=4*q*np.stack((2*x-1,2*y-1,(2*x-1)*(2*y-1),np.ones_like(x)),axis=1)
    return np.hstack([data,3*(a+b),2*(b-a),extra]),c,prior

def compress(frames,crf):
    n,h,w=frames.shape
    src=np.full((n,h*3//2,w),128,np.uint8)
    src[:,:h]=np.rint(16+219*frames.clip(0,1))
    def run(cmd,data):
        return subprocess.run(['ffmpeg','-nostdin','-loglevel','error','-threads','1']+cmd,
                              input=data,stdout=subprocess.PIPE,check=True).stdout
    bs=run(['-f','rawvideo','-pix_fmt','yuv420p','-s',str(w)+'x'+str(h),'-r','30','-i','pipe:0',
            '-c:v','libx264','-preset','fast','-threads','1','-crf',str(crf),'-f','h264','pipe:1'],src.tobytes())
    raw=run(['-f','h264','-i','pipe:0','-f','rawvideo','-pix_fmt','yuv420p','pipe:1'],bs)
    return ((np.frombuffer(raw,np.uint8).reshape(src.shape)[:,:h].astype(float)-16)/219).clip(0,1)

def movie(r,scale,crf):
    # Moving soft and sharp edges, wavy lines, intersections, low-contrast
    # ramps, curved stripes and mixed-frequency textures. Each tile moves
    # separately. The H.264 encoder sees the entire mosaic as one stream.
    n,h,w=12,96,128
    k=16
    s=scale
    shape=(1,h//k,1,w//k,1)
    def rand(a,b):
        return r.uniform(a,b,shape).astype(np.float32)
    x=(np.arange(k*s,dtype=np.float32)+.5)/s-k/2
    t=np.arange(n,dtype=np.float32).reshape(n,1,1,1,1)
    theta=rand(0,np.pi*2)
    dx,dy=np.cos(theta),np.sin(theta)
    u=x[None,None,None,None,:]+rand(-2.,2.)+rand(-.5,.5)*t
    v=x[None,None,:,None,None]+rand(-2.,2.)+rand(-.5,.5)*t
    z=u*dx+v*dy; cross=u*dy-v*dx
    wave=rand(.25,2.5)*np.sin(rand(.13,.56)*cross)
    bent=z+wave
    sharp=rand(.8,5.)
    edge=np.tanh(sharp*bent)
    ridge=np.tanh(sharp*np.cos(rand(.38,2.4)*bent))
    weave=np.sin(z*rand(.3,2.72))*.68+np.sin(cross*rand(.18,2.44))*.32
    dots=edge*np.tanh(rand(.3,4.)*np.sin(rand(.28,1.75)*cross))
    field=np.choose(r.integers(0,5,shape),[edge,ridge,weave,dots,.6*ridge+.4*weave])
    amplitude=rand(.045,.425)
    clean=(.5+rand(-1.,1.)*(.455-amplitude)+amplitude*field).reshape(n,h*s,w*s)
    small=clean.reshape(n,h,s,w,s).mean(axis=(2,4))
    decoded=compress(small,crf)
    return decoded,clean

def compressed(r,count,scale,crf):
    lr,hr=movie(r,scale,crf)
    i=r.integers(0,len(lr),count)
    yy=r.integers(2*scale,(lr.shape[1]-2)*scale,count)
    xx=r.integers(2*scale,(lr.shape[2]-2)*scale,count)
    gt=hr[i,yy,xx]
    x,y=(xx+.5)/scale-.5,(yy+.5)/scale-.5
    u,v=x.astype(int),y.astype(int)
    a,b=np.meshgrid(np.arange(-1,3),np.arange(-1,3))
    patch=lr[i[:,None,None],v[:,None,None]+b,u[:,None,None]+a]
    return patch,gt,x-u,y-v

def dataset(seed,count,rounds):
    r=np.random.default_rng(seed)
    def stack(patch,gt,x,y):
        a,c,prior=features(patch,x,y)
        return np.column_stack((a,c,prior,gt)).astype(np.float32)
    parts=[stack(*base.patches(r,count,g)) for g in range(6)]
    clean=len(parts)*count
    for i in range(rounds):
        for crf in [19,26,31,36]:
            for scale in [2,3]:
                parts.append(stack(*compressed(r,count//2,scale,crf)))
    all_data=np.vstack(parts)
    return all_data[:,:20].copy(),all_data[:,20],all_data[:,21],all_data[:,22],clean

def learn(steps):
    r=np.random.default_rng(71161)
    x,c,prior,gt,_=dataset(289621,23000,2)
    print('Training on',len(c),'patches',flush=True)
    y=np.clip(gt-prior-c,-.17,.17)*25.
    params=[r.normal(0,sigma,shape).astype('f4') for sigma,shape in
            [(.20,(20,32)),(.19,(32,12)),(.22,(12,))]]
    a,b,v=params
    m=[np.zeros_like(z) for z in params]
    s=[np.zeros_like(z) for z in params]
    for k in range(1,steps+1):
        ii=r.integers(len(y),size=512)
        data=x[ii]
        p=data@a
        j=1/np.sqrt(1+p*p)
        h=p*j
        q=h@b
        z=1/np.sqrt(1+q*q)
        g=q*z
        err=g@v-y[ii]
        de=np.clip(err,-1.05,1.05)/len(ii)
        dv=g.T@de
        dq=(de[:,None]*v)*(z*z*z)
        db=h.T@dq
        da=data.T@((dq@b.T)*(j*j*j))
        rate=.006 if k<steps*.53 else .0025 if k<steps*.84 else .00055
        for l,grad in enumerate((da,db,dv)):
            m[l]=.9*m[l]+.1*grad
            s[l]=.999*s[l]+.001*grad**2
            params[l]-=rate*m[l]/(np.sqrt(s[l])+1e-8)
    return a,b,v*.04

def predict(params,x,prior):
    def act(v):
        return v/np.sqrt(1+v*v)
    a,b,v=params
    return prior+act(act(x@a)@b)@v

def validate(params):
    x,c,prior,y,n=dataset(488837,4096,1)
    sr=predict(params,x,prior)
    for key,slic in [('patterns',slice(0,n)),('H.264',slice(n,None))]:
        rms=lambda value:float(np.sqrt(np.mean((value[slic]-y[slic])**2)))*255
        result=[rms(value) for value in (c,c+prior,c+sr)]
        print(key,'raw RMSE (8 bit) linear, quadratic, learned',np.round(result,4))
        assert result[2] < min(result[:2])

def fmt(v):
    return ','.join('%.5f'%z for z in v)

def export(params):
    a,b,v=params
    lines=['''// Joint reconstruction from H.264 and clean examples, 20x32x12x1.
// Vectorized signed activations preserve contrast reversal and flat fields.
float hiroAiPlus(vec2 base,vec2 f,vec2 a,vec2 b,float y,vec3 color) {
    float contrast=max(max(abs(a.x),abs(a.y)),max(abs(b.x),abs(b.y)));
    if (contrast<=0.009) return 0.0;
    vec2 p=4.0*f*(1.0-f), lap=a+b, grad=b-a;
    float tl=lum(base), tr=lum(base+vec2(uTexel.x,0.0));
    float bl=lum(base+vec2(0.0,uTexel.y)), br=lum(base+uTexel);
    float q=br-bl-tr+tl;
    vec2 jump=vec2(tr-tl,bl-tl)+q*f.yx-0.5*grad;
    vec2 t=p*jump, d=2.0*f-1.0;
    vec2 uv=base+f*uTexel, other=vec2(uTexel.x,-uTexel.y);
    vec2 left=vec2(lum(uv-uTexel),lum(uv+other))-y;
    vec2 right=vec2(lum(uv+uTexel),lum(uv-other))-y;
    vec4 x0=vec4(4.0*lap,3.0*grad);
    vec4 x1=vec4(4.0*lap*p,6.0*t);
    vec4 x2=vec4(6.0*t*d,8.0*t*d*d);
    vec4 x3=vec4(3.0*(left+right),2.0*(right-left));
    vec4 x4=4.0*q*vec4(d,d.x*d.y,1.0);
    float prediction=-0.125*dot(p,lap);
    vec4 h,r0,r1,r2;''']
    for j in range(0,32,4):
        for i in range(5):
            mat=fmt(a[i*4:i*4+4,j:j+4].ravel())
            lines.append('    h'+('=' if i==0 else '+=')+'mat4('+mat+')*x'+str(i)+';')
        lines.append('    h*=inversesqrt(1.0+h*h);')
        for i in range(3):
            mat=fmt(b[j:j+4,i*4:i*4+4].ravel())
            lines.append('    r'+str(i)+('=' if j==0 else '+=')+'mat4('+mat+')*h;')
    for i in range(3):
        t='r'+str(i)
        lines.append('    prediction+=dot('+t+'*inversesqrt(1.0+'+t+'*'+t+'),vec4('+fmt(v[i*4:i*4+4])+'));')
    lines.append('''    float gate=smoothstep(0.009,0.048,contrast);
    return clamp((prediction-dot(color,Y)+y)*gate,-0.11,0.11);
}''')
    return '\n'.join(lines)+'\n'

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('destination',type=Path)
    p.add_argument('--steps',type=int,default=54000)
    args=p.parse_args()
    model=learn(args.steps)
    validate(model)
    args.destination.write_text(export(model))
