#!/usr/bin/env python3
"""Run the exact fragment program and its sampler2D variant on surfaceless Mesa.
Needs libEGL, GLESv2, Mesa DRI (llvmpipe), Python 3 and NumPy.
The sole argument, if given, is the path to QualityShader.java.
"""
import ctypes as C
from ctypes import c_uint as U, c_int as I, c_void_p as V, c_char_p as S, c_float as F
import json
import os
from pathlib import Path
import re
import sys
import numpy as np

os.environ.update(EGL_PLATFORM='surfaceless', LIBGL_ALWAYS_SOFTWARE='1')
egl = C.CDLL('libEGL.so.1')
gl = C.CDLL('libGLESv2.so.2')


def api(lib, name, result, *args):
    f = getattr(lib, name)
    f.argtypes = args
    f.restype = result
    return f


def proc(name, result, *args):
    address = api(egl, 'eglGetProcAddress', V, S)(name.encode())
    assert address, name
    return C.CFUNCTYPE(result, *args)(address)


def ints(*values):
    return (I * len(values))(*values)


def context():
    d = api(egl, 'eglGetDisplay', V, V)(None)
    assert d and api(egl, 'eglInitialize', U, V, V, V)(d, None, None)
    assert api(egl, 'eglBindAPI', U, U)(0x30A0)
    cfg, num = V(), I()
    attribs = ints(0x3033, 1, 0x3040, 0x40, 0x3038)
    assert api(egl, 'eglChooseConfig', U, V, V, V, I, V)(d, attribs, C.byref(cfg), 1, C.byref(num)) and num.value
    c = api(egl, 'eglCreateContext', V, V, V, V, V)(d, cfg, None, ints(0x3098, 3, 0x3038))
    assert c and api(egl, 'eglMakeCurrent', U, V, V, V, V)(d, None, None, c)
    return d, c


display, ctx = context()
get_string = api(gl, 'glGetString', S, U)
print(get_string(0x1F01).decode(), get_string(0x1F02).decode())
extensions = get_string(0x1F03).decode().split()
assert 'GL_EXT_color_buffer_float' in extensions
source_file = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).with_name('QualityShader.java')
parts = re.findall(r'^\s*(".*")\s*[+;]\s*$', source_file.read_text(), re.M)
fs = ''.join(json.loads(part) for part in parts)
assert fs.startswith('#version 300 es\n')
regular = fs.replace('#extension GL_OES_EGL_image_external_essl3 : require\n', '').replace('samplerExternalOES', 'sampler2D')
vs = '''#version 300 es
precision highp float;
out highp vec2 vUv;
uniform vec4 uRect;
void main() {
    vec2 v = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    vUv = mix(uRect.xy, uRect.zw, v);
    gl_Position = vec4(v * 2.0 - 1.0, 0.0, 1.0);
}'''


def shader(kind, src):
    sh = api(gl, 'glCreateShader', U, U)(kind)
    api(gl, 'glShaderSource', None, U, I, V, V)(sh, 1, C.byref(S(src.encode())), None)
    gl.glCompileShader(sh)
    status = I()
    gl.glGetShaderiv(sh, 0x8B81, C.byref(status))
    if not status.value:
        buf = C.create_string_buffer(4096)
        gl.glGetShaderInfoLog(sh, len(buf), None, buf)
        raise AssertionError(buf.value)
    return sh


def program(src):
    p = api(gl, 'glCreateProgram', U)()
    for kind, code in ((0x8B31, vs), (0x8B30, src)):
        sh = shader(kind, code)
        gl.glAttachShader(p, sh)
        gl.glDeleteShader(sh)
    gl.glLinkProgram(p)
    ok = I()
    gl.glGetProgramiv(p, 0x8B82, C.byref(ok))
    if not ok.value:
        buf = C.create_string_buffer(4096)
        gl.glGetProgramInfoLog(p, len(buf), None, buf)
        raise AssertionError(buf.value)
    return p


T, EXT, RGBA, FB = 0x0DE1, 0x8D65, 0x1908, 0x8D40
programs = {T: program(regular)}
if 'GL_OES_EGL_image_external_essl3' in extensions:
    programs[EXT] = program(fs)
print("Compiled and linked:", 'sampler2D', 'samplerExternalOES' if EXT in programs else '(OES unsupported)')
tex_image = api(gl, 'glTexImage2D', None, U, I, I, I, I, I, U, U, V)
uni = api(gl, 'glGetUniformLocation', I, U, S)
uni1 = api(gl, 'glUniform1f', None, I, F)
uni2 = api(gl, 'glUniform2f', None, I, F, F)
uni4 = api(gl, 'glUniform4f', None, I, F, F, F, F)
gl.glDisable(0x0BD0)  # dithering
gl.glPixelStorei(0x0CF5, 1)


def texture(kind, filt):
    name = U()
    gl.glGenTextures(1, C.byref(name))
    gl.glBindTexture(kind, name)
    for pname, value in ((0x2800, filt), (0x2801, filt), (0x2802, 0x812F), (0x2803, 0x812F)):
        gl.glTexParameteri(kind, pname, value)
    return name


def draw(src, out, gain, kind=T, bounds=(0,0,0,0), rect=(0,0,1,1)):
    h, w = src.shape[:2]
    ow, oh = out
    src = np.ascontiguousarray(src, np.uint8)
    assert src.shape == (h, w, 4)
    fb = U()
    gl.glGenFramebuffers(1, C.byref(fb))
    gl.glBindFramebuffer(FB, fb)
    color = texture(T, 0x2600)  # nearest for output
    tex_image(T, 0, 0x8814, ow, oh, 0, RGBA, 0x1406, None)  # RGBA32F
    gl.glFramebufferTexture2D(FB, 0x8CE0, T, color, 0)
    assert gl.glCheckFramebufferStatus(FB) == 0x8CD5
    tex = texture(T, 0x2601)  # linear for input
    tex_image(T, 0, 0x8058, w, h, 0, RGBA, 0x1401, src.ctypes.data)
    names = [tex, color]
    if kind == EXT:
        image = proc('eglCreateImageKHR', V, V, V, U, V, V)(
            display, ctx, 0x30B1, tex.value, ints(0x30D2, 1, 0x3038))
        assert image
        names.append(texture(EXT, 0x2601))
        proc('glEGLImageTargetTexture2DOES', None, U, V)(EXT, image)
    gl.glViewport(0, 0, ow, oh)
    p = programs[kind]
    gl.glUseProgram(p)
    gl.glUniform1i(uni(p,b'uVideo'), 0)
    uni2(uni(p,b'uTexel'), 1/w, 1/h)
    uni4(uni(p,b'uRect'), *rect)
    uni4(uni(p,b'uBounds'), *bounds)
    uni1(uni(p,b'uStrength'), gain)
    gl.glDrawArrays(4, 0, 3)
    pixels = np.empty((oh,ow,4), np.float32)
    api(gl, 'glReadPixels', None, I,I,I,I,U,U,V)(0,0,ow,oh,RGBA,0x1406,pixels.ctypes.data)
    err = gl.glGetError()
    assert err == 0, hex(err)
    if kind == EXT:
        proc('eglDestroyImageKHR', U, V, V)(display, image)
    gl.glDeleteFramebuffers(1, C.byref(fb))
    for name in names:
        gl.glDeleteTextures(1, C.byref(name))
    return pixels


def rgba(level):
    v = np.asarray(level, dtype=np.uint8)
    return np.stack((v, v, v, np.full_like(v, 255)), axis=-1)


def maxabs(x):
    return float(np.abs(x).max())


def check(kind):
    rng = np.random.default_rng(826)
    label = 'samplerExternalOES' if kind == EXT else 'sampler2D'
    print(label)
    tol = 3e-6
    count = 0

    def render(src, size, gain, **kw):
        nonlocal count
        count += 1
        pix = draw(src, size, gain, kind, **kw)
        assert np.isfinite(pix).all()
        assert pix.min() >= -tol and pix.max() <= 1.0 + tol
        return pix

    # Neutral and saturated flats, a 1-pixel source and nonuniform alpha.
    for color in [(0,0,0,255), (255,255,255,255), (23,169,83,192), (221,0,71,255)]:
        for dim in (1,8):
            solid = np.full((dim,dim,4), color, np.uint8)
            flat = render(solid, (31,11), 1)
            assert maxabs(flat - np.asarray(color)/255.) < tol
    noise = rgba(rng.integers(122,127, size=(64,64)))
    assert maxabs(render(noise, (128,128), 0) - render(noise, (128,128), 1)) < tol
    ramp = rgba(np.tile(np.arange(64)*4, (32,1)))
    drift = render(ramp, (128,64), 0) - render(ramp, (128,64), 1)
    assert maxabs(drift[:,3:-3]) < tol and 255*maxabs(drift) < 0.01
    print('  Flats, ramp interior and <=4-code noise unchanged; clamped ramp border drift {:.4f} code'.format(255*maxabs(drift)))

    step = rgba(np.tile([32]*16+[224]*16, (32,1)))
    baseline = render(step, (64,64), 0)
    edge = render(step, (64,64), .70)
    mid = baseline[31,31:33,0]*255
    new = edge[31,31:33,0]*255
    assert maxabs(mid - [80,176]) < .01 and new[0] < mid[0] and new[1] > mid[1]
    pct = 100 * ((new[1]-new[0])/(mid[1]-mid[0]) - 1)
    print('  2x step, codes 32 to 224, strength 0.70: {:.3f},{:.3f} -> {:.3f},{:.3f}, adjacent contrast +{:.2f}%'.format(*mid,*new,pct))
    assert maxabs(render(step.transpose(1,0,2),(64,64),.70)-edge.transpose(1,0,2)) < tol
    assert maxabs(render(step[:,::-1],(64,64),.70)-edge[:,::-1]) < tol
    for factor in (1,1.125,1.25,1.5,2,3,4,6,8):
        for gain in (.7,1.0):
            w = int(32*factor)
            y = render(step,(w,w),gain)[...,0]
            assert np.diff(y, axis=1).min() >= -tol
            assert y.min()*255 >= 32-.001 and y.max()*255 <= 224+.001
            assert maxabs(y[:,:w//2 - 5]-32/255) < tol
            assert maxabs(y[:,w//2 + 5:]-224/255) < tol
    print('  Steps monotone at 9 scales (1x to 8x), no undershoot or overshoot')

    # Strict local test. At integer magnification the +/- source texel samples
    # are exactly +/- magnification pixels in a zero-gain reference render.
    h,w = 64,128
    xx,yy = np.meshgrid(np.arange(w), np.arange(h))
    patterns = [rng.integers(0,256, size=(h,w,4),dtype=np.uint8),
                rgba(((xx+yy)%2)*255), rgba((xx==62)*255),
                rgba((xx > yy*1.75+8)*192+32),
                rgba(123 + 96*np.sin(.58*xx+.72*yy))]
    worst_ring = worst_chroma = largest_change = 0.
    tested = 0
    for data in patterns:
        for f in (2,4):
            size = (w*f,h*f)
            base = render(data,size,0)
            sharp = render(data,size,1)
            low, high = base.copy(), base.copy()
            for axis in (0,1):
                for sign in (-1,1):
                    n = base.shape[axis]
                    nb = np.take(base,(np.arange(n)+sign*f).clip(0,n-1), axis=axis)
                    np.minimum(low,nb,out=low)
                    np.maximum(high,nb,out=high)
            worst_ring = max(worst_ring,float((low-sharp).max()),float((sharp-high).max()))
            delta = (sharp-base)
            largest_change = max(largest_change,maxabs(delta))
            worst_chroma = max(worst_chroma,maxabs(delta[...,0]-delta[...,1]),maxabs(delta[...,2]-delta[...,1]))
            assert maxabs(delta[...,3]) == 0.
            tested += size[0]*size[1]
    assert worst_ring < tol and worst_chroma < tol and largest_change <= 0.044+tol
    print('  {:,} pixels across 5 patterns: max RGB excursion beyond local extrema {:.3g}, max channel-difference drift {:.3g}, alpha unchanged'.format(tested,worst_ring,worst_chroma))
    print('  Maximum absolute correction at full strength {:.3f} 8-bit codes'.format(255*largest_change))

    # Checking the crop with opposite, artificial border colors detects leakage.
    # The renderer is responsible for positioning center UVs inside the source crop.
    a, b = np.zeros((32,32,4),np.uint8), np.full((32,32,4),255,np.uint8)
    tile = rng.integers(0,256,size=(16,16,4),dtype=np.uint8)
    a[8:24,8:24] = b[8:24,8:24] = tile
    safe = (8.5/32, 8.5/32, 23.5/32, 23.5/32)
    transformed = (safe[2],safe[1],safe[0],safe[3])
    for r in (safe,transformed):
        pa = render(a,(96,96),1,bounds=safe,rect=r)
        pb = render(b,(96,96),1,bounds=safe,rect=r)
        assert maxabs(pa-pb) < tol
    print('  Crop and reversed-U crop reject external border pixels')
    assert maxabs(render(step,(64,64),-1) - baseline) < tol
    assert maxabs(render(step,(64,64),2) - render(step,(64,64),1)) < tol
    # Noninteger upscale through the same GL path at a realistic output size.
    photo = rgba(127 + 110*np.sin(.58*np.arange(1280)[None,:]+.24*np.arange(720)[:,None]))
    frame = render(photo,(1920,1080),.7)
    print('  1280x720 -> 1920x1080 rendered. {} draws passed'.format(count))
    return frame


if __name__ == '__main__':
    baseline = check(T)
    if EXT in programs:
        rendered = check(EXT)
        drift = maxabs(rendered-baseline)
        assert drift < 3e-6, drift
        print('OES vs sampler2D on the 1080p test: peak normalized difference {:.3g}'.format(drift))
