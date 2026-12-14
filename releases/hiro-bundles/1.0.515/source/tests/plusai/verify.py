#!/usr/bin/env python3
"""Compare shipped GLSL output with a CPU implementation on clean and coded patches."""
import sys
import re
from pathlib import Path
sys.dont_write_bytecode=True
import learn
import numpy as np
shader_dir=Path(__file__).resolve().parents[1]/'shader'
sys.path.insert(0,str(shader_dir))
source_override=Path(sys.argv.pop()) if len(sys.argv)>1 else None
import check_shader as gl

def extract(body):
    matrices=lambda key:np.array([np.fromstring(row,sep=',') for row in
           re.findall(key+r'\+?=mat4\(([-.0-9, ]+)\)',body)])
    a=matrices('h').reshape(8,5,4,4).transpose(1,2,0,3).reshape(20,32)
    b=matrices('r[012]').reshape(8,3,4,4).transpose(0,2,1,3).reshape(32,12)
    v=np.fromstring(','.join(re.findall(r'vec4\(([-.0-9, ]+)\)\);',body)),sep=',')
    assert v.size==12
    return a,b,v

body=re.search(r'float hiroAiPlus\([^{}]*\)\s*\{[^{}]+\}',
               source_override.read_text() if source_override else gl.fs).group()
params=extract(body)
learn.validate(params)
old=re.search(r'float hiroAi\([^{}]*\)\s*\{[^{}]+\}',gl.fs).group()
w=np.fromstring(','.join(re.findall(r'mat4\(([-.0-9, ]+)\)\*x[012]',old)),
                sep=',').reshape(4,3,4,4).transpose(1,2,0,3).reshape(12,16)
v=np.fromstring(','.join(re.findall(r'vec4\(([-.0-9, ]+)\)\);',old)),sep=',')
x,c,prior,gt,n=learn.dataset(552922,4096,1)
def gate(x,floor,width):
    contrast=.5*(np.abs(x[:,:2]/4)+np.abs(x[:,2:4]/3)).max(axis=1)
    t=np.clip((contrast-floor)/width,0,1)
    return t*t*(3-2*t)
u=x[:,:12]@w
prediction=prior+(u/np.sqrt(1+u*u))@v
previous=c+np.clip(prediction*.8*gate(x,.035,.07),-.035,.035)
new=c+np.clip(learn.predict(params,x,prior)*gate(x,.009,.039),-.11,.11)
for name,s in [('patterns',slice(0,n)),('H.264',slice(n,None))]:
    error=lambda out:np.sqrt(np.mean((out[s]-gt[s])**2))*255
    print(name,'standalone residual RMSE with gates on linear output (old/new)',
          np.round([error(previous),error(new)],4),'raw',np.round([error(c+prediction),error(c+learn.predict(params,x,prior))],4))
    assert error(new)<error(previous)

# Evaluate the active shader body at fixed phases on external GL textures.
# Interpolate each sample explicitly to separate ALU error from sampler precision.
source="""#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
uniform highp samplerExternalOES uVideo;
uniform vec2 uTexel;
uniform vec4 uBounds;
out vec4 fragColor;
const vec3 Y=vec3(.2126,.7152,.0722);
float sampleLR(vec2 p){return dot(texture(uVideo,p).rgb,Y);}
float interp(vec2 p, vec2 f) {
    float tl=sampleLR(p), tr=sampleLR(p+vec2(uTexel.x,0.0));
    float bl=sampleLR(p+vec2(0.0,uTexel.y)), br=sampleLR(p+uTexel);
    return mix(mix(tl,tr,f.x),mix(bl,br,f.x),f.y);
}
float lum(vec2 uv) {
    vec2 pos=uv/uTexel-0.5;
    return interp((floor(pos)+0.5)*uTexel,fract(pos));
}
"""+body+"""
void main() {
    vec2 f=uBounds.xy, base=(floor(gl_FragCoord.xy)*4.0+1.5)*uTexel;
    vec2 dx=vec2(uTexel.x,0.0),dy=dx.yx;
    float y=interp(base,f);
    vec2 a=vec2(interp(base-dx,f),interp(base-dy,f))-y;
    vec2 b=vec2(interp(base+dx,f),interp(base+dy,f))-y;
    float r=hiroAiPlus(base,f,a,b,y,vec3(y+uBounds.z));
    fragColor=vec4(.5+r,.5+r,.5+r,1.);
}
"""
assert gl.EXT in gl.programs
gl.programs[gl.EXT]=gl.program(source)
r=np.random.default_rng(907723)
n=32
patch=np.vstack([learn.base.patches(r,n*n//4,g)[0] for g in (0,1,2)]+
                [learn.compressed(r,n*n//4,3,29)[0]])
patch=np.rint(patch*255)/255
tiles=np.rint(patch.reshape(n,n,4,4).transpose(0,2,1,3).reshape(n*4,n*4)*255)
peak,count=0.,0
for scale in (2,3):
    phases=((np.arange(scale)+.5)/scale-.5)%1
    for i,x in enumerate(phases):
        for j,y in enumerate(phases):
            offset=.009*(i-j)
            data,c,prior=learn.features(patch,np.full(n*n,x),np.full(n*n,y))
            predicted=learn.predict(params,data,prior)
            cpu=np.clip((predicted-offset)*gate(data,.009,.039),-.11,.11)
            gpu=gl.draw(gl.rgba(tiles),(n,n),1.,gl.EXT,bounds=(x,y,offset,0))
            peak=max(peak,np.abs(gpu[...,0].ravel()-.5-cpu).max())
            count+=cpu.size
assert peak<2.e-5,peak
print('PASS',count,'external-texture inferences, maximum absolute error',peak)
