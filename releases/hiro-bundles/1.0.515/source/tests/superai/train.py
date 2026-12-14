#!/usr/bin/env python3
"""Train a small phase-aware residual regressor on original synthetic image pairs.

Python 3 and NumPy only. The shader is generated offline. No runtime training,
external dataset, media upload, model download or inference library is needed.
"""
import os
os.environ.update(OPENBLAS_NUM_THREADS="1", OMP_NUM_THREADS="1",
                  MKL_NUM_THREADS="1", BLIS_NUM_THREADS="1")
import argparse
from pathlib import Path
import numpy as np

def patches(r, n, group):
    """Synthetic 4x4 low-resolution patches and a clean subpixel target."""
    def draw(a,b):
        return r.uniform(a,b,(n,1,1))
    x,y=np.meshgrid(np.arange(-1,3),np.arange(-1,3))
    theta=draw(0,np.pi*2)
    dx,dy=np.cos(theta),np.sin(theta)
    origin=draw(-1.5,1.5)
    scale=r.integers(2,4,(n,1,1))
    def phase():
        lattice=(np.floor(draw(0,1)*scale)+.5)/scale-.5
        return np.where(draw(0,1)<.65,lattice%1,draw(0,1))
    fx,fy=phase(),phase()
    width=draw(.7,3.4)
    freq=draw(.07,.425)*np.pi*2
    stripe=draw(.26,1.25)
    blend=draw(.05,.55)
    amplitude=draw(.036,.42)
    curvature=draw(-.07,.07)
    def target(u,v):
        cross=(u-.5)*dy-(v-.5)*dx
        t=(u-.5)*dx+(v-.5)*dy+origin
        if group==0:
            field=np.tanh(width*(t+curvature*cross*cross))
        elif group==1:
            field=np.sin(freq*t)*.85
        elif group==2:
            field=(np.tanh(width*(t+stripe))-np.tanh(width*(t-stripe)))-1
        elif group==3:
            field=(1-blend)*np.sin(freq*t)+blend*np.sin((2.78-.5*freq)*cross+.6)
        elif group==4:
            field=np.tanh(width*t)*np.tanh(width*(cross-origin*.75))
        else:
            field=(np.sin(freq*t)*.55+np.tanh(width*(t-.8*cross))*.45)
        return .5+amplitude*field
    hr=target(fx,fy)
    # Pixel integration with 2x2 and 3x3 box samples. A fraction of the
    # inputs use a narrower footprint to also simulate pre-sharpened clips.
    radius=np.where(draw(0,1)<.7,1,draw(0,1))
    lr=0
    for i in (-1,0,1):
        for j in (-1,0,1):
            lx=np.where(scale==2,i*.25,i/3)*radius
            ly=np.where(scale==2,j*.25,j/3)*radius
            lr=lr+target(x+lx,y+ly)*np.where(scale==2,(i*j!=0)/4,1/9)
    lr+=r.normal(size=lr.shape)*draw(0,.005)
    lr=np.round(lr*255)/255
    return lr,hr[:,0,0],fx[:,0,0],fy[:,0,0]

def features(lr,fx,fy):
    def sample(i,j):
        u,v=1+i,1+j
        return ((1-fx)*((1-fy)*lr[:,v,u]+fy*lr[:,v+1,u])+
                fx*((1-fy)*lr[:,v,u+1]+fy*lr[:,v+1,u+1]))
    c=sample(0,0)
    a=np.stack((sample(-1,0)-c,sample(0,-1)-c),axis=1)
    b=np.stack((sample(1,0)-c,sample(0,1)-c),axis=1)
    f=np.stack((fx,fy),axis=1)
    p=4*f*(1-f)
    lap,grad=a+b,b-a
    h=lr[:,1,2]-lr[:,1,1]
    v=lr[:,2,1]-lr[:,1,1]
    q=lr[:,2,2]-lr[:,2,1]-h
    jump=np.stack((h+fy*q,v+fx*q),axis=1)-.5*grad
    t=p*jump
    data=np.hstack((4*lap,3*grad,4*lap*p,6*t,12*t*(f-.5),
                    8*t*(2*f-1)**2))
    analytic=-.125*np.sum(p*lap,axis=1)
    return data,c,analytic

def dataset(seed,n):
    rng=np.random.default_rng(seed)
    sets=[]
    for g in range(6):
        lr,hr,x,y=patches(rng,n,g)
        data,base,prior=features(lr,x,y)
        sets.append(np.column_stack((data,base,prior,hr)))
    m=np.vstack(sets).astype(np.float32)
    return m[:,:12].copy(),m[:,12],m[:,13],m[:,14]

def train():
    r=np.random.default_rng(120281)
    x,c,prior,gt=dataset(83455,22000)
    y=np.clip(gt-prior-c,-.12,.12)*25
    w=r.normal(0,.28,(12,16)).astype(np.float32)
    v=r.normal(0,.08,16).astype(np.float32)
    params=[w,v]
    m=[np.zeros_like(z) for z in params]
    s=[np.zeros_like(z) for z in params]
    for k in range(1,14701):
        ii=r.integers(len(y),size=512)
        data=x[ii]
        pre=data@w
        inv=(1+pre**2)**(-.5)
        hidden=pre*inv
        error=hidden@v-y[ii]
        grad=np.clip(error,-.78,.78)/len(ii)
        dw=data.T@((grad[:,None]*v)*inv**3)
        dv=hidden.T@grad
        rate=.011 if k<8500 else .004 if k<13000 else .001
        for l,der in enumerate((dw,dv)):
            m[l]=.9*m[l]+.1*der
            s[l]=.999*s[l]+.001*der**2
            params[l]-=rate*m[l]/(s[l]**.5+1e-8)
    return w,v

def validate(w,v):
    x,c,base,y=dataset(73182,4096)
    a=x@w
    estimate=base+(.04*(a/np.sqrt(1+a*a))@v)
    for name,out in [('bilinear',c),('phase prior',c+base),('network',c+estimate)]:
        e=(out-y)*255
        print(name,'RMSE %.4f'%np.sqrt(np.mean(e**2)),'by fixture',
              np.sqrt(np.mean(e.reshape(6,-1)**2,axis=1)).round(3))
    assert np.mean((c+estimate-y)**2)<np.mean((c+base-y)**2)

def fmt(v):
    return ','.join('%.7f'%z for z in v)

def export(w,v):
    lines=['''// 12 phase-aware inputs, 16 learned nonlinear units, one luma residual.
// The bias-free model is odd under contrast reversal. Four cell samples
// estimate the slope relative to the existing axial differences.
float hiroAi(vec2 base,vec2 f,vec2 a,vec2 b,float y,vec3 color) {
    vec2 p=4.0*f*(1.0-f), lap=a+b, grad=b-a;
    float tl=lum(base), tr=lum(base+vec2(uTexel.x,0.0));
    float bl=lum(base+vec2(0.0,uTexel.y)), br=lum(base+uTexel);
    vec2 jump=vec2(tr-tl,bl-tl)+(br-bl-tr+tl)*f.yx-0.5*grad;
    vec2 t=p*jump, d=2.0*f-1.0;
    vec4 x0=vec4(4.0*lap,3.0*grad);
    vec4 x1=vec4(4.0*lap*p,6.0*t);
    vec4 x2=vec4(6.0*t*d,8.0*t*d*d);
    float prediction=-0.125*dot(p,lap);
    vec4 h;''']
    for j in range(0,16,4):
        for i in range(3):
            matrix=fmt(w[i*4:i*4+4,j:j+4].ravel())
            lines.append('    '+('h=' if i==0 else 'h+=')+'mat4('+matrix+')*x'+str(i)+';')
        lines.append('    prediction+=dot(h*inversesqrt(1.0+h*h),vec4('+fmt(.04*v[j:j+4])+'));')
    lines.append('''    float contrast=max(max(abs(a.x),abs(a.y)),max(abs(b.x),abs(b.y)));
    float gate=smoothstep(0.035,0.105,contrast);
    return clamp((prediction-dot(color,Y)+y)*0.80*gate,-0.035,0.035);
}''')
    return '\n'.join(lines)+'\n'

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('destination',type=Path)
    args=parser.parse_args()
    w,v=train()
    validate(w,v)
    args.destination.write_text(export(w,v))
