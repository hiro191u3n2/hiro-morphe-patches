#!/usr/bin/env python3
"""Check the actual exported weights and compare GLES inference with NumPy."""
from pathlib import Path
import re
import sys

sys.dont_write_bytecode=True
import train
import numpy as np
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'shader'))
import check_shader as gl

# Read the active model constants from the shipped program, allowing
# retraining on other CPU/BLAS builds to be tested without hash assumptions.
body=re.search(r'float hiroAi\([^{}]*\)\s*\{[^{}]+\}',gl.fs).group()
weights=re.findall(r'mat4\(([-.0-9, ]+)\)\*x[012]',body)
output=re.findall(r'vec4\(([-.0-9, ]+)\)\);',body)
assert len(weights)==12 and len(output)==4
w=np.fromstring(','.join(weights),sep=',').reshape(4,3,4,4).transpose(1,2,0,3).reshape(12,16)
v=np.fromstring(','.join(output),sep=',')/.04
train.validate(w,v)

# Give each output pixel one 4x4 patch. Sample the exact LR lattice,
# avoiding driver-dependent rounding inside the bilinear sampler.
source="""#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
uniform highp samplerExternalOES uVideo;
uniform vec2 uTexel;
uniform vec4 uBounds;
out vec4 fragColor;
const vec3 Y=vec3(.2126,.7152,.0722);
float lum(vec2 p){return dot(texture(uVideo,p).rgb,Y);}
float interp(vec2 p, vec2 f) {
    float tl=lum(p), tr=lum(p+vec2(uTexel.x,0.0));
    float bl=lum(p+vec2(0.0,uTexel.y)), br=lum(p+uTexel);
    return mix(mix(tl,tr,f.x),mix(bl,br,f.x),f.y);
}
"""+body+"""
void main() {
    vec2 f=uBounds.xy, base=(floor(gl_FragCoord.xy)*4.0+1.5)*uTexel;
    vec2 dx=vec2(uTexel.x,0.0),dy=dx.yx;
    float y=interp(base,f);
    vec2 a=vec2(interp(base-dx,f),interp(base-dy,f))-y;
    vec2 b=vec2(interp(base+dx,f),interp(base+dy,f))-y;
    float r=hiroAi(base,f,a,b,y,vec3(y+uBounds.z));
    fragColor=vec4(.5+r,.5+r,.5+r,1.);
}
"""
assert gl.EXT in gl.programs
gl.programs[gl.EXT]=gl.program(source)
rng=np.random.default_rng(4076)
n=32
patch=np.vstack([train.patches(rng,n*n//4,g)[0] for g in (0,1,2,4)])
tiles=np.rint(patch.reshape(n,n,4,4).transpose(0,2,1,3).reshape(n*4,n*4)*255)
peak,count=0.,0
for scale in (2,3):
    phases=((np.arange(scale)+.5)/scale-.5)%1
    for i,x in enumerate(phases):
        for j,y in enumerate(phases):
            offset=.009*(i-j)
            data,c,prior=train.features(patch,np.full(n*n,x),np.full(n*n,y))
            hidden=data@w
            predicted=prior+.04*(hidden/np.sqrt(1+hidden**2))@v
            contrast=.5*(np.abs(data[:,:2]/4)+np.abs(data[:,2:4]/3)).max(axis=1)
            u=np.clip((contrast-.035)/.07,0,1)
            gate=u*u*(3-2*u)
            cpu=np.clip((predicted-offset)*.8*gate,-.035,.035)
            gpu=gl.draw(gl.rgba(tiles),(n,n),1.,gl.EXT,bounds=(x,y,offset,0))
            peak=max(peak,np.abs(gpu[...,0].ravel()-.5-cpu).max())
            count+=cpu.size
assert peak<1.e-5,peak
print('PASS',count,'external-texture inferences, maximum absolute error',peak)
