#!/usr/bin/env python3
"""Run the exact fragment program and its sampler2D variant on surfaceless Mesa.
Needs libEGL, GLESv2, Mesa DRI (llvmpipe), Python 3 and NumPy.
The input is generated RGBA8 or RGB10_A2 in a 2D texture or external EGLImage.
History uses the previous rendered RGBA8 framebuffer copied into a persistent
RGB8 texture with glCopyTexSubImage2D, without a host-side image round trip.
Tests exercise sampler arithmetic and GPU output, not Android decoder YUV to
RGB conversion, screen calibration, user-visible playback speed or thermals.
The optional argument is a path to QualityShader.java.
"""
import ctypes as C
from ctypes import c_uint as U, c_int as I, c_void_p as V, c_char_p as S, c_float as F
import hashlib
import json
import os
from pathlib import Path
import re
import sys
import numpy as np

os.environ.update(EGL_PLATFORM='surfaceless', LIBGL_ALWAYS_SOFTWARE='1')
os.environ.setdefault('LP_NUM_THREADS', '3')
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
source_file = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).resolve().parents[2]/'quality'/'QualityShader.java'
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


# The reference does a single hardware bilinear sample. Use the same vertex
# program, sampler type, source image and output format as the filtered image.
linear_programs = {}


def linear(kind):
    if kind not in linear_programs:
        code = """#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
in highp vec2 vUv;
uniform highp samplerExternalOES uVideo;
out vec4 fragColor;
void main(){ fragColor = texture(uVideo,vUv); }
"""
        if kind == T:
            code = code.replace('#extension GL_OES_EGL_image_external_essl3 : require\n', '').replace('samplerExternalOES', 'sampler2D')
        linear_programs[kind] = program(code)
    return linear_programs[kind]


RGB10_A2, REV10 = 0x8059, 0x8368


class History:
    """Reusable screen-space feedback storage. Copy before reading the framebuffer."""
    def __init__(self, size, ten=False):
        self.size = size
        self.ten = ten
        self.valid = False
        self.copies = 0

    def __enter__(self):
        gl.glActiveTexture(0x84C1)
        self.name = texture(T, 0x2600)
        gl.glTexStorage2D(T, 1, RGB10_A2 if self.ten else 0x8051, *self.size)
        gl.glActiveTexture(0x84C0)
        assert gl.glGetError() == 0
        return self

    def copy(self):
        gl.glActiveTexture(0x84C1)
        gl.glCopyTexSubImage2D(T,0,0,0,0,0,*self.size)
        gl.glActiveTexture(0x84C0)
        assert gl.glGetError() == 0
        self.valid = True
        self.copies += 1

    def __exit__(self, *ignored):
        gl.glDeleteTextures(1, C.byref(self.name))


def draw(src, out, gain, kind=T, bounds=(0,0,0,0), rect=(0,0,1,1), unorm=False,
         history=None, update=True, anime=False, tier=0, ten=False, restore=0.0, multi=False, ai=False,
         boost=0, compare=0., face=(0.,0.,0.,0.), past=(), save_to=None):
    h, w = src.shape[:2]
    ow, oh = out
    if ten:
        assert src.shape == (h,w,3) and src.min() >= 0 and src.max() <= 1023
        r,g,b = np.moveaxis(src.astype(np.uint32),-1,0)
        src = np.ascontiguousarray(r | (g<<10) | (b<<20) | np.uint32(3<<30))
    else:
        src = np.ascontiguousarray(src, np.uint8)
        assert src.shape == (h, w, 4)
    fb = U()
    gl.glGenFramebuffers(1, C.byref(fb))
    gl.glBindFramebuffer(FB, fb)
    color = texture(T, 0x2600)  # nearest for output
    fmt, ty = (0x8058, 0x1401) if unorm else (0x8814, 0x1406)
    if ten:
        fmt,ty = RGB10_A2,REV10
    tex_image(T, 0, fmt, ow, oh, 0, RGBA, ty, None)
    gl.glFramebufferTexture2D(FB, 0x8CE0, T, color, 0)
    assert gl.glCheckFramebufferStatus(FB) == 0x8CD5
    tex = texture(T, 0x2601)  # linear for input
    tex_image(T, 0, RGB10_A2 if ten else 0x8058, w, h, 0, RGBA, REV10 if ten else 0x1401, src.ctypes.data)
    names = [tex, color]
    if kind == EXT:
        image = proc('eglCreateImageKHR', V, V, V, U, V, V)(
            display, ctx, 0x30B1, tex.value, ints(0x30D2, 1, 0x3038))
        assert image
        names.append(texture(EXT, 0x2601))
        proc('glEGLImageTargetTexture2DOES', None, U, V)(EXT, image)
    gl.glViewport(0, 0, ow, oh)
    p = linear(kind) if gain is None else programs[kind]
    gl.glUseProgram(p)
    gl.glUniform1i(uni(p,b'uVideo'), 0)
    uni4(uni(p,b'uRect'), *rect)
    if gain is not None:
        gl.glUniform1i(uni(p,b'uHistory'), 1)
        gl.glUniform1i(uni(p,b'uUseHistory'), int(history is not None and history.valid))
        gl.glUniform1i(uni(p,b'uAnime'), int(anime))
        gl.glUniform1i(uni(p,b'uTier'), tier)
        uni2(uni(p,b'uTexel'), 1/w, 1/h)
        uni4(uni(p,b'uBounds'), *bounds)
        uni1(uni(p,b'uStrength'), gain)
        uni1(uni(p,b'uRestore'), restore)
        gl.glUniform1i(uni(p,b'uMultiSr'), int(multi))
        gl.glUniform1i(uni(p,b'uAiSr'), int(ai))
        gl.glUniform1i(uni(p,b'uBoost'), int(boost))
        uni1(uni(p,b'uCompareX'), compare)
        face_loc = uni(p,b'uFace')
        if face_loc >= 0:
            uni4(face_loc,*face)
        count = 0
        if history is not None:
            gl.glActiveTexture(0x84C1)
            gl.glBindTexture(T, history.name)
            count = int(history.valid)
        assert len(past) <= 3 and (not past or count)
        for unit in range(2,5):
            if unit-2 < len(past):
                old = past[unit-2]
                assert old.valid and old.size == out
                count += 1
                gl.glActiveTexture(0x84C0+unit)
                gl.glBindTexture(T, old.name)
            gl.glUniform1i(uni(p,('uPast%d'%unit).encode()), unit if unit<=count else 1)
        gl.glUniform1i(uni(p,b'uPastCount'),count)
        gl.glActiveTexture(0x84C0)
        uni2(uni(p,b'uRatio'), abs(rect[2]-rect[0])*w/ow, abs(rect[3]-rect[1])*h/oh)
    gl.glDrawArrays(4, 0, 3)
    if history is not None and update:
        assert (unorm or ten) and history.size == out and tier == 0 and history.ten == ten
        history.copy()
    if save_to is not None:
        assert unorm and save_to.size == out and not update and not ten
        gl.glActiveTexture(0x84C1)
        gl.glBindTexture(T, save_to.name)
        save_to.copy()
    pixels = np.empty((oh,ow), np.uint32) if ten else np.empty((oh,ow,4), np.uint8 if unorm else np.float32)
    api(gl, 'glReadPixels', None, I,I,I,I,U,U,V)(0,0,ow,oh,RGBA,ty,pixels.ctypes.data)
    err = gl.glGetError()
    assert err == 0, hex(err)
    if kind == EXT:
        proc('eglDestroyImageKHR', U, V, V)(display, image)
    gl.glDeleteFramebuffers(1, C.byref(fb))
    for name in names:
        gl.glDeleteTextures(1, C.byref(name))
    if ten:
        assert np.all(pixels>>30 == 3)
        return np.stack([(pixels>>offset)&1023 for offset in (0,10,20)], axis=-1).astype(np.int32)
    return pixels.astype(np.float32)/255.0 if unorm else pixels


def rgba(level):
    v = np.asarray(level, dtype=np.uint8)
    return np.stack((v, v, v, np.full_like(v, 255)), axis=-1)


def maxabs(x):
    return float(np.abs(x).max())


def rms(data):
    return float(np.sqrt(np.mean(data*data)))


def check(kind):
    rng = np.random.default_rng(826)
    label = 'samplerExternalOES' if kind == EXT else 'sampler2D'
    print(label)
    tol = 3e-6
    count = 0
    digest = hashlib.sha256()
    for u in (b'uRatio', b'uBounds', b'uStrength', b'uTexel', b'uVideo',
              b'uHistory', b'uUseHistory', b'uAnime', b'uTier'):
        assert uni(programs[kind], u) >= 0, u

    def render(src, size, gain, **kw):
        nonlocal count
        count += 1
        pix = draw(src, size, gain, kind, **kw)
        assert np.isfinite(pix).all()
        assert pix.min() >= -tol and pix.max() <= 1.0 + tol
        digest.update(pix)
        return pix

    def grayscale(src, size, gain, **kw):
        pix = render(src, size, gain, **kw)
        assert maxabs(pix[..., 0]-pix[..., 1]) < tol and maxabs(pix[..., 1]-pix[..., 2]) < tol
        return pix[..., 0]*255

    # No DC drift in black, white, tinted, or saturated constant fields.
    for color in [(0,0,0,255), (255,255,255,255), (23,169,83,192), (221,0,71,255)]:
        for dim in (1,8,48):
            solid = np.full((dim,dim,4), color, np.uint8)
            flat = render(solid,(24,24),1)
            assert maxabs(flat - np.asarray(color)/255.) < tol
    step = rgba(np.tile([32]*16+[224]*16, (32,1)))
    baseline = render(step, (64,64), None)
    assert maxabs(render(step, (64,64), 0)-baseline) < tol
    edge = render(step, (64,64), 1)
    mid = baseline[31,31:33,0]*255
    new = edge[31,31:33,0]*255
    assert maxabs(mid - [80,176]) < .01 and new[0] < mid[0] and new[1] > mid[1]
    pct = 100 * ((new[1]-new[0])/(mid[1]-mid[0]) - 1)
    print('  2x step, codes 32 to 224, full gain: {:.3f},{:.3f} -> {:.3f},{:.3f}, adjacent contrast +{:.2f}%'.format(*mid,*new,pct))
    assert maxabs(render(step.transpose(1,0,2),(64,64),1)-edge.transpose(1,0,2)) < tol
    assert maxabs(render(step[:,::-1],(64,64),1)-edge[:,::-1]) < tol
    for w in (12,16,20,24,32,36,40,48,64,96,128):
        for gain in (.4,1.0):
            y = grayscale(step,(w,w),gain)
            assert np.diff(y, axis=1).min() >= -.001, (w, gain, np.diff(y, axis=1).min())
            assert y.min() >= 32-.001 and y.max() <= 224+.001
            assert maxabs(y[:,:w//2 - 5]-32) < .001
            assert maxabs(y[:,w//2 + 5:]-224) < .001
    print('  Steps monotone at 11 scales (0.375x to 4x), no undershoot or overshoot')

    # At integer magnification the four samples a source texel away are
    # integer offsets in a corresponding bilinear reference render.
    h,w = 64,128
    xx,yy = np.meshgrid(np.arange(w), np.arange(h))
    patterns = [rng.integers(0,256, size=(h,w,4),dtype=np.uint8),
                rgba(((xx+yy)%2)*255), rgba((xx==62)*255),
                rgba((xx > yy*1.75+8)*192+32),
                rgba(123 + 96*np.sin(.58*xx+.72*yy))]
    worst_ring = worst_chroma = largest_change = 0.
    tested = 0
    for data in patterns:
        for f in (1,2,4):
            size = (w*f,h*f)
            base = render(data,size,None)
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
            if data is not patterns[0]:
                assert maxabs(delta[...,0]-delta[...,1]) < tol and maxabs(delta[...,2]-delta[...,1]) < tol
            assert maxabs(delta[...,3]) == 0.
            tested += size[0]*size[1]
    print('  {:,} pixels across 5 patterns: max RGB excursion beyond local extrema {:.3g}, max channel-difference drift {:.3g}, alpha unchanged'.format(tested,worst_ring,worst_chroma))
    print('  Maximum absolute change from GL_LINEAR at full gain {:.3f} codes'.format(255*largest_change))
    # Color edges are intentionally reconstructed. Keep the original no-overshoot
    # and peak-correction limits, and require exact neutrality on achromatic inputs.
    assert worst_ring < tol and worst_chroma <= .040+tol and largest_change <= .044+tol
    assert maxabs(render(step,(64,64),-1) - baseline) < tol
    assert maxabs(render(step,(64,64),2) - edge) < tol

    a, b = np.zeros((32,32,4),np.uint8), np.full((32,32,4),255,np.uint8)
    tile = rng.integers(0,256,size=(16,16,4),dtype=np.uint8)
    a[8:24,8:24] = b[8:24,8:24] = tile
    safe = (8.5/32, 8.5/32, 23.5/32, 23.5/32)
    for r in ((.25,.25,.75,.75),(.75,.25,.25,.75),(.25,.75,.75,.25)):
        for size in ((32,32),(8,8)):
            pa = render(a,size,1,bounds=safe,rect=r)
            pb = render(b,size,1,bounds=safe,rect=r)
            assert maxabs(pa-pb) < tol
    print('  Upscale and downscale reject outside texels in regular, reversed-U and reversed-V crops')

    # A low-contrast staircase is a reproducible way to inspect quantization,
    # spatial dithering, edge softening and exact repeatability on an RGBA8 target.
    bands = rgba(40+3*(xx//8))
    ramp = rgba(44+xx)
    stair = grayscale(bands,(w,h),.35)
    rendered = grayscale(bands,(w,h),.35,unorm=True)
    assert np.array_equal(rendered,grayscale(bands,(w,h),.35,unorm=True))
    mean = rendered.mean(axis=0)
    rms_dither = rms(rendered-mean)
    variation = maxabs(mean[8::8]-mean[7:-1:8])
    print('  RGBA8 staircase: maximum 3-code transition -> {:.3f}, dither RMS {:.3f}, mean drift {:.4f}'.format(variation,rms_dither,float(np.mean(rendered-bands[...,0]))))
    assert variation < 2.1 and .05 < rms_dither < .5
    assert abs(float(np.mean(rendered-bands[...,0]))) < .05
    assert maxabs(stair-bands[...,0]) <= 1.5
    smooth = grayscale(ramp,(w,h),.35)[:,4:-4]
    print('  Ramp deviation, max {:.3f}, mean {:.4f}'.format(maxabs(smooth-ramp[:,4:-4,0]),float(np.mean(smooth-ramp[:,4:-4,0]))))
    assert maxabs(smooth-ramp[:,4:-4,0]) < .51
    assert abs(float(np.mean(smooth-ramp[:,4:-4,0]))) < .02

    # No extra contrast in a noisy flat field. Mild oscillations next to a
    # high-contrast boundary should shrink without shifting the boundary.
    noise = rgba(rng.integers(120,129,size=(64,128)))
    ref_noise = float(np.std(noise[...,0]))
    noise_sd = float(np.std(grayscale(noise,(w,h),.35)))
    levels = np.where(xx<64,64,180)
    mask = (xx>=61)&(xx<=66)
    assert .5*ref_noise <= noise_sd <= .85*ref_noise
    residual = []
    for phase in (xx,yy,xx+yy):
        ripple = rgba(levels + mask*4*((phase%2)*2-1))
        filtered = grayscale(ripple,(w,h),.35)
        residual.append(rms((filtered-levels)[mask]))
        assert maxabs(filtered-levels) <= 4.001
    print('  Noise SD {:.3f} -> {:.3f}, edge ripple RMS 4 -> {:.3f}, {:.3f}, {:.3f} codes'.format(ref_noise,noise_sd,*residual))
    assert max(residual) < 2.5

    # A filter that removes noise at 1:1 can sharpen it during reconstruction.
    # Compare the same edge with and without ±4-code oscillations at each gain
    # so the intended change in edge profile is excluded from this metric.
    size = (w*2,h*2)
    ROI = np.s_[:,w-8:w+8]
    clean = rgba(levels)
    sharp_edge = grayscale(clean,size,1)[ROI]
    linear_edge = grayscale(clean,size,None)[ROI]
    for phase in (xx,yy,xx+yy):
        ripple = rgba(levels + mask*4*((phase%2)*2-1))
        raw = grayscale(ripple,size,None)[ROI]-linear_edge
        reduced = grayscale(ripple,size,1)[ROI]-sharp_edge
        print('  2x edge ripple RMS {:.3f} -> {:.3f} codes'.format(rms(raw),rms(reduced)))
        assert rms(reduced) < .85*rms(raw)
        assert maxabs(reduced) <= 4.001

    # A moving diagonal sampled from a smooth analytical edge. Compare its
    # interior to the exact same continuous function at destination centers.
    def line(x,y,phase):
        return 128+85*np.tanh((y-.625*x+8.0-phase)*1.15)

    ox,oy = np.meshgrid((np.arange(2*w)+.5)/2-.5,(np.arange(2*h)+.5)/2-.5)
    region = (np.abs(oy-.625*ox+8)<3.5)&(oy>4)&(oy<h-5)
    baseline_err, edge_err, means = [], [], []
    for phase in np.arange(8)/8:
        src = rgba(np.rint(line(xx,yy,phase)))
        target = line(ox,oy,phase)[region]
        base = grayscale(src,(2*w,2*h),None)[region]
        actual = grayscale(src,(2*w,2*h),1)[region]
        baseline_err.append(rms(base-target))
        edge_err.append(rms(actual-target))
        means.append(float(np.mean(actual-target)))
    print('  Moving diagonal RMS {:.3f} -> {:.3f} codes, peak frame mean deviation {:.3f}'.format(np.mean(baseline_err),np.mean(edge_err),maxabs(means)))
    assert np.max(np.divide(edge_err,baseline_err)) < .60 and maxabs(means)<.2

    # Tiny diagonal sine bars approximate a continuous high-detail test chart.
    # Use an interior crop to exclude unavoidable border extension.
    for fx,fy in ((.22,0),(.16,.16),(.05,.26)):
        def wave(x,y):
            return 128+72*np.sin(2*np.pi*(fx*x+fy*y))
        bars = rgba(np.rint(wave(xx,yy)))
        target = wave(ox,oy)[6:-6,6:-6]
        base = grayscale(bars,(2*w,2*h),None)[6:-6,6:-6]
        actual = grayscale(bars,(2*w,2*h),1)[6:-6,6:-6]
        before, after = rms(base-target), rms(actual-target)
        print('  2x sine bars ({:.2f}, {:.2f}) RMS {:.3f} -> {:.3f} codes'.format(fx,fy,before,after))
        assert after < before*.95

    # Downscaling averages RGB. Check actual color and alpha independently
    # on a noisy patch using its 4x4 support at odd and fractional phases.
    for out in ((96,48),(64,32),(43,22)):
        ow,oh = out
        src = patterns[0]
        flat = render(src,out,None)
        filtered = render(src,out,.4)
        assert maxabs(filtered[...,3]-flat[...,3]) < tol
        u = np.floor((np.arange(ow)+.5)*w/ow-.5).astype(int)
        v = np.floor((np.arange(oh)+.5)*h/oh-.5).astype(int)
        low = np.ones_like(filtered)
        high = np.zeros_like(filtered)
        for du in (-1,0,1,2):
            for dv in (-1,0,1,2):
                sample = src[np.clip(v[:,None]+dv,0,h-1),np.clip(u+du,0,w-1)]/255.
                np.minimum(low,sample,out=low)
                np.maximum(high,sample,out=high)
        assert (filtered-low).min() >= -tol and (filtered-high).max() <= tol

    # Realistic geometry and RGBA8 quantization. At 1.5x decimation the output
    # Nyquist frequency is 1/3 cycle per input texel. Use two isolated stripes
    # to confirm alias suppression and low-frequency contrast retention.
    widths = np.arange(3840)
    uhd = np.empty((2160,3840,4),dtype=np.uint8)
    uhd[...,3] = 255
    uhd[:1080,:,:3] = np.rint(128+96*np.sin(2*np.pi*.4375*widths))[:,None]
    uhd[1080:,:,:3] = np.rint(128+96*np.sin(2*np.pi*.05*widths))[:,None]
    def chart(gain):
        output = grayscale(uhd,(2560,1440),gain,unorm=True)
        return rms(output[5:715,5:-5]-128), rms(output[725:-5,5:-5]-128)
    a0, p0 = chart(None)
    a1, p1 = chart(.4)
    print('  3840x2160 -> 2560x1440 alias RMS {:.3f} -> {:.3f}, passband {:.3f} -> {:.3f}'.format(a0,a1,p0,p1))
    assert a1 < a0*.6 and abs(p1/p0-1) < .025
    del uhd

    def pattern(w,h):
        x = (np.arange(w)+.5)*(1280/w)-.5
        y = (np.arange(h)+.5)*(720/h)-.5
        return 127+110*np.sin(.89*x[None,:]+.58*y[:,None])
    photo = rgba(np.rint(pattern(1280,720)))
    target = pattern(1920,1080)[4:-4,4:-4]
    before = rms(grayscale(photo,(1920,1080),None,unorm=True)[4:-4,4:-4]-target)
    after = rms(grayscale(photo,(1920,1080),.85,unorm=True)[4:-4,4:-4]-target)
    print('  1280x720 -> 1920x1080 diagonal texture RMS {:.3f} -> {:.3f} codes'.format(before,after))
    assert after < before*.85
    check_picture(render,grayscale)
    check_detail(render,grayscale)
    print('  {} draws passed, float and RGBA8 checksum {}'.format(count,digest.hexdigest()))
    return digest.digest()


def check_detail(render, grayscale):
    """Compare the 8-bit step response with measured 1.0.492 fixtures."""
    # Sweep subtexel offsets. One edge at a particular alignment is a poor
    # predictor of sharpness, especially at non-integral reduction ratios.
    w,h=288,144
    x=np.tile(np.arange(w),(h,1))
    edges=[rgba(np.rint(128+96*np.tanh((x-w/2-phase)/1.6)))
           for phase in np.arange(16)/16]
    flat=rgba(np.random.default_rng(123).integers(124,133,(h,w)))
    # Previous Mesa readings use exactly the same source images and gains.
    for scale,gain,old,noise_limit in (
            (1,.35,56.750,1.80), (4/3,.80,45.250,1.21),
            (2,1,30.8125,1.15), (2/3,.40,72.000,1.21),
            (1/2,.40,81.375,.95), (1/3,.40,109.490,1.02)):
        size=round(w*scale),round(h*scale)
        traces=np.stack([grayscale(edge,size,gain,unorm=True).mean(axis=0)
                         for edge in edges])
        slope=np.diff(traces,axis=1)
        peak=float(slope.max(axis=1).mean())
        noise=float(np.std(grayscale(flat,size,gain,unorm=True)))
        print('  {:.3f}x soft-edge mean peak step {:.3f} -> {:.3f}, flat SD {:.3f}'.format(
            scale,old,peak,noise))
        assert slope.min() >= -.001 and traces.min() >= 32 and traces.max() <= 224
        assert old*1.006 < peak < old*1.16 and noise < noise_limit

    # Degrading to tier 2 preserves the integrated base without extra taps.
    # The added downscale detail must leave alpha and chroma unchanged and
    # must reject a fine pattern that reverses at the output sampling pitch.
    size=192,96
    stripes=rgba(np.rint(128+96*np.sin(2*np.pi*.4375*x)))
    def reduced(data,tier):
        return render(data,size,.4,tier=tier)*255
    base=reduced(stripes,2)
    assert maxabs(base-reduced(stripes,0)) < .001
    color=edges[6].copy()
    color[...,0]+=19
    color[...,2]-=17
    color[...,3]=x%256
    base=reduced(color,2)
    changes=[]
    for level in (0,1):
        diff=reduced(color,level)-base
        assert maxabs(diff[...,3]) == 0
        assert maxabs(diff[...,:3]-diff[...,:1]) < .001
        assert maxabs(diff[...,:3]) <= .030*255+.001
        changes.append(rms(diff[...,:3]))
    assert changes[0] > changes[1] > .05
    print('  Reduced detail, high and balanced RMS {:.3f}, {:.3f}, neutral chroma and alpha'.format(
        *changes))


def check_picture(render, grayscale):
    """Small, repeatable v491 fixtures. Report errors in 8-bit codes."""
    w,h = 128,64
    size = w,h
    big = 2*w,2*h
    xx,yy = np.meshgrid(np.arange(w),np.arange(h))
    rng = np.random.default_rng(23496)
    tol = .002

    # RGB-domain chroma test. Keep the luma transition sharp while blurring
    # R minus Y with [1,2,1] at an edge. Color correction should approach the
    # unblurred chroma without moving the decoded luminance edge.
    weights = np.array([.2126,.7152,.0722])
    def color_edge(axis, phase):
        hi = axis >= axis.max()//2+1
        luma = np.where(hi,155,100)
        # The even integer color vector changes Y by only .0416 code.
        # Every blurred channel is exactly representable in RGBA8.
        color = np.array([24,-8,8])
        signed = np.where(hi,1,-1)*phase
        original = signed*(color[0]-color@weights)
        blurred = .25*(np.roll(signed,1,axis=1 if axis is xx else 0)+2*signed+
                       np.roll(signed,-1,axis=1 if axis is xx else 0))
        pix = rgba(luma)
        pix[...,:3] = luma[...,None]+blurred[...,None]*color
        return pix, original, np.abs(axis-axis.max()*.5)<1
    for axis in (xx,yy):
        for phase in (-1,1):
            src, cr, area = color_edge(axis,phase)
            rgb = src[...,:3].astype(float)
            out = render(src,size,.35)[...,:3]*255
            y0,y1 = rgb@weights,out@weights
            before = rms((rgb[...,0]-y0-cr)[area])
            after = rms((out[...,0]-y1-cr)[area])
            print('  Chroma transition residual {:.3f} -> {:.3f}, luma shift {:.3f}'.format(before,after,maxabs(y1-y0)))
            assert after < .95*before and maxabs(y1-y0) < .5
            assert maxabs((out-rgb)[~area & (axis>3) & (axis<axis.max()-3)]) < tol

    # Low-amplitude block edges, then a harder control edge that must stay.
    for axis in (xx,yy):
        boundary = axis.max()//2+1
        for amplitude in (6,8,10,32):
            chart = np.where(axis<boundary,100,100+amplitude)
            filtered = grayscale(rgba(chart),size,.35)
            diff = filtered[axis==boundary].mean()-filtered[axis==boundary-1].mean()
            print('  Block/control step {} -> {:.3f}'.format(amplitude,diff))
            assert filtered.min() >= 100-tol and filtered.max() <= 100+amplitude+tol
            assert abs(float(np.mean(filtered-chart))) < .05
            if amplitude > 20:
                assert abs(float(diff)-amplitude) < tol
            else:
                assert .12*amplitude < diff < .80*amplitude
        # A similarly weak real edge between the block-grid positions should
        # not be filtered solely because it has low contrast.
        real_edge = np.where(axis<boundary+2,100,108)
        assert maxabs(grayscale(rgba(real_edge),size,.35)-real_edge) < tol
    noise = rng.integers(-4,5,size=(h,w))
    dark = grayscale(rgba(24+noise),size,.35)
    middle = grayscale(rgba(124+noise),size,.35)
    print('  Noise RMS raw {:.3f}, middle {:.3f}, dark {:.3f}'.format(rms(noise),rms(middle-124),rms(dark-24)))
    assert rms(dark-24) < .95*rms(middle-124)
    assert abs(float(dark.mean())-24) < .10

    # Colored animation fill and a crisp diagonal stroke. The input is color
    # noise superposed on uniform paint, with no changes in opacity.
    rgb = np.array([179,113,86])
    flat = rgba(xx)
    flat[...,:3] = rgb+rng.integers(-3,4,(h,w,3))
    results = [render(flat,size,.35,anime=mode)[...,:3]*255 for mode in (False,True)]
    std0,std1 = [rms(a-rgb) for a in results]
    print('  Paint noise RMS, regular {:.3f}, anime {:.3f}'.format(std0,std1))
    assert std1 < .97*std0 and maxabs(results[1].mean(axis=(0,1))-rgb) < .15
    ink = rgba(np.where(np.abs(yy-.625*xx+8)<2,32,224))
    standard = grayscale(ink,big,1)
    anime = grayscale(ink,big,1,anime=True)
    transition = (standard>35)&(standard<221)
    line0,line1 = [float(np.abs(a[transition]-128).mean()) for a in (standard,anime)]
    print('  Diagonal stroke mean transition contrast {:.3f} -> {:.3f}'.format(line0,line1))
    assert line1 > line0+.05
    assert anime.min() >= 32-tol and anime.max() <= 224+tol
    assert abs(float(np.mean(anime-standard))) < .2

    # The exact previous output is copied on the GPU into the same RGB8
    # resource every draw. The control path differs only in history use.
    for level in (26,122):
        current, temporal = [],[]
        with History(size) as hist:
            for frame in range(12):
                field = rgba(level+rng.integers(-4,5,(h,w)))
                current.append(grayscale(field,size,.35,unorm=True)-level)
                temporal.append(grayscale(field,size,.35,unorm=True,history=hist)-level)
            assert hist.copies == 12 and np.array_equal(current[0],temporal[0])
        current,temporal = np.array(current),np.array(temporal)
        n0,n1 = rms(current[1:]),rms(temporal[1:])
        f0,f1 = rms(np.diff(current,axis=0)),rms(np.diff(temporal,axis=0))
        print('  RGB8 history level {} noise RMS {:.3f} -> {:.3f}, frame delta {:.3f} -> {:.3f}'.format(level,n0,n1,f0,f1))
        assert n1 < .95*n0 and f1 < .95*f0
        assert abs(float(np.mean(temporal[1:]))) < .1

    # Slow flat changes should not lag behind the current source. A hard
    # scene change must not transfer chroma or detail from the prior image.
    with History(size) as hist:
        for v in (10,13,16,21,20,80,240,0,255):
            src = rgba(np.full((h,w),v))
            out = grayscale(src,size,.35,unorm=True,history=hist)
            assert maxabs(out-v)<tol, (v,out.min(),out.max())
        for color in ((16,174,43,225),(240,100,58,83),(45,163,32,146)):
            frame = np.full((h,w,4),color,np.uint8)
            frame[...,:3] += rng.integers(0,6,(h,w,3),dtype=np.uint8)
            now = render(frame,size,.35,unorm=True)
            filtered = render(frame,size,.35,unorm=True,history=hist)
            assert np.array_equal(now,filtered)
        hist.valid=False
        reset = render(frame,size,.35,unorm=True,history=hist)
        assert np.array_equal(now,reset)
    print('  No ghost pixels on hard color cuts, flat fades and history reset')

    # Exercise feedback through the distinct 3:2 reduction branch, matching
    # the UHD-to-1440p ratio above on a smaller animated fixture.
    down0,down1 = [],[]
    with History(size) as hist:
        for frame in range(9):
            patch = rgba(45+rng.integers(-5,6,(96,192)))
            down0.append(grayscale(patch,size,.4,unorm=True)-45)
            down1.append(grayscale(patch,size,.4,unorm=True,history=hist)-45)
        scene = rgba(200+rng.integers(-6,7,(96,192)))
        actual = grayscale(scene,size,.4,unorm=True,history=hist)
        assert np.array_equal(actual,grayscale(scene,size,.4,unorm=True))
    down0,down1 = np.array(down0),np.array(down1)
    a,b = rms(down0[1:]),rms(down1[1:])
    print('  3:2 reduction with RGB8 history, noise RMS {:.3f} -> {:.3f}'.format(a,b))
    assert np.array_equal(down0[0],down1[0]) and b < .95*a

    # No trailing edge on a moving high-contrast object at 2x, including a
    # direction change. A fixed RGB history indexed in source pixels would
    # perturb the wrong pixels here.
    errors=[]
    with History(big) as hist:
        for d in (8,9,10,11,13,18,10,9,66,70,69):
            src = rgba(np.where((xx>=d)&(xx<d+11)&(yy>=12)&(yy<52),229,27))
            a = grayscale(src,big,1,unorm=True)
            b = grayscale(src,big,1,unorm=True,history=hist)
            errors.append(maxabs(b-a))
    print('  Moving hard rectangle maximum temporal residue {:.3f}'.format(max(errors)))
    assert max(errors)<tol

    jitter0,jitter1 = [],[]
    ir = np.s_[:,2*(w//2)-2:2*(w//2)+2]
    with History(big) as hist:
        for i in range(10):
            jitter = (1-2*(i%2))*3
            src = rgba(np.where(xx<64,40,212)+(xx==63)*jitter)
            jitter0.append(grayscale(src,big,1,unorm=True)[ir])
            jitter1.append(grayscale(src,big,1,unorm=True,history=hist)[ir])
    j0,j1 = rms(np.diff(jitter0,axis=0)),rms(np.diff(jitter1,axis=0))
    print('  Stationary edge flicker frame delta RMS {:.3f} -> {:.3f}'.format(j0,j1))
    assert j0>1 and j1<.95*j0

    # Degraded tiers do not sample feedback. Even with the history flag set,
    # their rendering must be deterministic and retain pure endpoint levels.
    tier_results=[]
    textured_ink = rgba(ink[...,0].astype(int)+rng.integers(-4,5,ink.shape[:2]))
    for level in (0,1,2):
        edge = grayscale(ink,big,1,unorm=True,tier=level)
        assert edge.min()>=32-tol and edge.max()<=224+tol
        # Tiers may agree on a clean line where neither deblocking nor noise
        # reduction is needed. A textured line also exercises those branches.
        tier_results.append(grayscale(textured_ink,big,1,unorm=True,tier=level))
        for ratio, gain in ((size,.35),((64,32),.4),(big,1)):
            const = np.full((h,w,4),(22,127,206,195),np.uint8)
            assert maxabs(render(const,ratio,gain,tier=level)*255-const[0,0]) < tol
        if level:
            with History(size) as hist:
                seed=rgba(125+rng.integers(-4,5,(h,w)))
                render(seed,size,.35,unorm=True,history=hist)
                control=render(seed,size,.35,unorm=True,tier=level)
                no_history=render(seed,size,.35,unorm=True,tier=level,history=hist,update=False)
                assert np.array_equal(control,no_history)
    tier_delta = [rms(a-b) for a,b in zip(tier_results,tier_results[1:])]
    print('  Tier transition stroke differences {:.3f} and {:.3f} codes'.format(*tier_delta))
    assert min(tier_delta)>0 and max(tier_delta)<10


if __name__ == '__main__':
    baseline = check(T)
    if EXT in programs:
        assert check(EXT) == baseline
        print('All results identical with OES and sampler2D')
