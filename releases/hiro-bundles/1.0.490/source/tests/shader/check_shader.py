#!/usr/bin/env python3
"""Run the exact fragment program and its sampler2D variant on surfaceless Mesa.
Needs libEGL, GLESv2, Mesa DRI (llvmpipe), Python 3 and NumPy.
The input is generated RGBA8 in either a 2D texture or external EGLImage.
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


def draw(src, out, gain, kind=T, bounds=(0,0,0,0), rect=(0,0,1,1), unorm=False):
    h, w = src.shape[:2]
    ow, oh = out
    src = np.ascontiguousarray(src, np.uint8)
    assert src.shape == (h, w, 4)
    fb = U()
    gl.glGenFramebuffers(1, C.byref(fb))
    gl.glBindFramebuffer(FB, fb)
    color = texture(T, 0x2600)  # nearest for output
    fmt, ty = (0x8058, 0x1401) if unorm else (0x8814, 0x1406)
    tex_image(T, 0, fmt, ow, oh, 0, RGBA, ty, None)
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
    p = linear(kind) if gain is None else programs[kind]
    gl.glUseProgram(p)
    gl.glUniform1i(uni(p,b'uVideo'), 0)
    uni4(uni(p,b'uRect'), *rect)
    if gain is not None:
        uni2(uni(p,b'uTexel'), 1/w, 1/h)
        uni4(uni(p,b'uBounds'), *bounds)
        uni1(uni(p,b'uStrength'), gain)
        uni2(uni(p,b'uRatio'), abs(rect[2]-rect[0])*w/ow, abs(rect[3]-rect[1])*h/oh)
    gl.glDrawArrays(4, 0, 3)
    pixels = np.empty((oh,ow,4), np.uint8 if unorm else np.float32)
    api(gl, 'glReadPixels', None, I,I,I,I,U,U,V)(0,0,ow,oh,RGBA,ty,pixels.ctypes.data)
    err = gl.glGetError()
    assert err == 0, hex(err)
    if kind == EXT:
        proc('eglDestroyImageKHR', U, V, V)(display, image)
    gl.glDeleteFramebuffers(1, C.byref(fb))
    for name in names:
        gl.glDeleteTextures(1, C.byref(name))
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
    for u in (b'uRatio', b'uBounds', b'uStrength', b'uTexel', b'uVideo'):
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
            assert maxabs(delta[...,3]) == 0.
            tested += size[0]*size[1]
    print('  {:,} pixels across 5 patterns: max RGB excursion beyond local extrema {:.3g}, max channel-difference drift {:.3g}, alpha unchanged'.format(tested,worst_ring,worst_chroma))
    print('  Maximum absolute change from GL_LINEAR at full gain {:.3f} codes'.format(255*largest_change))
    assert worst_ring < tol and worst_chroma < tol and largest_change <= .044+tol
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
    print('  {} draws passed, float and RGBA8 checksum {}'.format(count,digest.hexdigest()))
    return digest.digest()


if __name__ == '__main__':
    baseline = check(T)
    if EXT in programs:
        assert check(EXT) == baseline
        print('All results identical with OES and sampler2D')
