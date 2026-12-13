#!/usr/bin/env python3
"""Numerical GLES3 checks for MX motion estimation and presentation.

Run with Python 3, NumPy and Mesa EGL/GLES. Optional argument: QualityMotionShader.java.
Both input frames are synthetic, post-correction RGB images. Every estimate and every
candidate frame comes from the production shaders on llvmpipe. Frame pacing and
hardware decoder output are separate tests. Numbers are in 8-bit RGB code units.
"""

import ctypes as C
from pathlib import Path
import sys
import re
import json
import numpy as np

sys.dont_write_bytecode = True
shader_path = (Path(sys.argv[1]) if len(sys.argv) > 1 else
               Path(__file__).resolve().parents[2]/'quality'/'QualityMotionShader.java')
# Share the EGL context and minimal ctypes API with the scaling tests.
args = sys.argv
try:
    sys.argv = args[:1]
    import check_shader as g
finally:
    sys.argv = args

gl, T, FB, RGBA = g.gl, g.T, g.FB, g.RGBA
UNSIGNED_BYTE, U, I, V = 0x1401, g.U, g.I, g.V
upload = g.api(gl, 'glTexSubImage2D', None, U, I, I, I, I, I, U, U, V)
read_pixels = g.api(gl, 'glReadPixels', None, I, I, I, I, U, U, V)
draws = [0, 0]


def source(name):
    src = shader_path.read_text()
    match = re.search(r'\bString\s+'+name+r'\s*=\s*((?:"(?:[^"\\]|\\.)*"\s*\+?\s*)+);', src)
    assert match, name
    text = ''.join(json.loads(token) for token in re.findall(r'"(?:[^"\\]|\\.)*"', match[1]))
    assert text.startswith('#version 300 es')
    return text


def compile_motion():
    g.vs = source('VERTEX')
    estimate = g.program(source('FLOW'))
    mix = g.program(source('MIX'))
    for p in (estimate, mix):
        gl.glUseProgram(p)
        for idx, key in enumerate([b'uPrev', b'uNext']+([b'uFlow'] if p == mix else [])):
            location = g.uni(p, key)
            assert location >= 0, key
            gl.glUniform1i(location, 2+idx)
    assert gl.glGetError() == 0
    return estimate, mix


estimate, mix = compile_motion()
phase = g.uni(mix, b'uPhase')
assert phase >= 0


def size(image):
    return image.shape[1], image.shape[0]


class Pair:
    """Uploads endpoints once, estimates once and renders any number of phases."""
    def __init__(self, a, b):
        assert a.shape == b.shape and a.ndim == 3 and a.shape[2] == 3
        assert a.dtype == b.dtype == np.uint8
        self.a, self.b = a, b
        w, h = size(a)
        self.wh = (w, h)
        self.grid = ((w+7)//8, (h+7)//8)

    def __enter__(self):
        self.fb = U()
        gl.glGenFramebuffers(1, C.byref(self.fb))
        gl.glBindFramebuffer(FB, self.fb)
        self.tex = []
        for i, wh in enumerate((self.wh, self.wh, self.grid, self.wh)):
            gl.glActiveTexture(0x84C2+i)
            self.tex.append(g.texture(T, 0x2601))  # GL_LINEAR, GL_CLAMP_TO_EDGE
            gl.glTexStorage2D(T, 1, 0x8058, *wh)  # GL_RGBA8 as in the player
            if i < 2:
                rgba = np.full((wh[1], wh[0], 4), 255, np.uint8)
                rgba[:, :, :3] = (self.a, self.b)[i]
                upload(T, 0, 0, 0, *wh, RGBA, UNSIGNED_BYTE, rgba.ctypes.data)
        self.flow = self._render(2, self.grid, estimate)
        return self

    def _render(self, i, wh, program, t=None):
        w, h = wh
        gl.glFramebufferTexture2D(FB, 0x8CE0, T, self.tex[i], 0)
        assert gl.glCheckFramebufferStatus(FB) == 0x8CD5
        gl.glViewport(0, 0, w, h)
        gl.glUseProgram(program)
        if t is not None:
            g.uni1(phase, t)
        gl.glDrawArrays(4, 0, 3)
        pixels = np.empty((h, w, 4), np.uint8)
        read_pixels(0, 0, w, h, RGBA, UNSIGNED_BYTE, pixels.ctypes.data)
        err = gl.glGetError()
        assert not err, hex(err)
        draws[i-2] += 1
        return pixels

    def render(self, t):
        out = self._render(3, self.wh, mix, t)
        assert (out[:, :, 3] == 255).all()
        return out[:, :, :3]

    def __exit__(self, *_):
        gl.glDeleteFramebuffers(1, C.byref(self.fb))
        for texture in self.tex:
            gl.glDeleteTextures(1, C.byref(texture))
        gl.glActiveTexture(0x84C0)
        assert gl.glGetError() == 0


def uniform(w, h, c):
    return np.full((h, w, 3), c, np.uint8)


def texture(w, h, dx=0, dy=0):
    """A translation with known subpixel truth, no circular padding."""
    y, x = np.ogrid[:h, :w]
    x = x.astype(np.float32)-dx
    y = y.astype(np.float32)-dy
    base = 116+36*np.sin(x*.193+y*.031)+25*np.cos(y*.259+x*.066)
    base += 30*np.sin(.32*x-.421*y)+19*np.cos(.483*x+.38*y)
    rgb = np.stack([base+11*np.sin(y*.363), base+11*np.cos(x*.113), base+26], axis=-1)
    return np.rint(np.clip(rgb, 0, 255)).astype(np.uint8)


def rect(w, h, dx=0, dy=0, bar=False):
    """Flat, opaque object with subpixel edge coverage."""
    y, x = np.ogrid[:h, :w]
    left = w//3+dx
    bottom = h//4+dy
    right = left+(7 if bar else w//4)
    top = bottom+h//2
    coverage = np.clip(np.minimum(x+1-left, right-x), 0, 1)*np.clip(np.minimum(y+1-bottom, top-y), 0, 1)
    return np.rint(22+coverage[..., None]*np.array([208, 169, 81])).astype(np.uint8)


def rms(x, y):
    return np.sqrt(np.mean((x.astype(np.float32)-y)**2)).item()


def centroid(rgb):
    m = rgb[:, :, 0].astype(np.float64)-22
    return np.array([(m.sum(axis=i) @ np.arange(rgb.shape[1-i]))/m.sum() for i in (0, 1)])


def comparisons(a, b, out, truth, t, roi):
    closest = a if t < .5 else b
    blend = (1-t)*a[roi].astype(np.float32)+t*b[roi]
    return np.array([rms(closest[roi], truth[roi]), rms(blend, truth[roi]), rms(out[roi], truth[roi])])


def boundaries():
    samples = [(texture(317, 179), texture(317, 179, 5, 3))]
    rng = np.random.default_rng(17)
    still = rng.integers(0, 256, (179, 317, 3), dtype=np.uint8)
    samples.append((still, still))
    for a, b in samples:
        with Pair(a, b) as pair:
            for t, expected in [(0, a), (1, b), (0, a), (1, b)]:
                assert np.array_equal(pair.render(t), expected), ('endpoint', t)
            if a is b:
                for t in (.1, .25, .5, .75, .99):
                    assert np.array_equal(pair.render(t), still), ('static', t)
            else:
                first = pair.render(.5)
                pair.render(.75)
                assert np.array_equal(first, pair.render(.5))
    for c in [(0, 0, 0), (255, 255, 255), (82, 39, 121)]:
        img = uniform(137, 83, c)
        with Pair(img, img) as pair:
            for t in (0, .125, .333, .5, .75, .875, 1):
                assert np.array_equal(pair.render(t), img), ('uniform', c, t)
    # Both a flat cut and two unrelated, color-separated scenes. A hard cut
    # must retain a single endpoint. A frame-wide dissolve would fail here.
    flat = uniform(132, 75, (255, 39, 17)), uniform(132, 75, (10, 18, 230))
    a = texture(251, 139)//4
    b = 191+texture(251, 139, 12, -8)[:, :, ::-1]//4
    # Equal luminance is not sufficient evidence of motion across a color cut.
    color_cut = uniform(137, 87, (220, 0, 0)), uniform(137, 87, (0, 65, 0))
    for prev, curr in [flat, (a, b), color_cut]:
        with Pair(prev, curr) as pair:
            for t in (0, .125, .375, .499, .5, .501, .625, .875, 1):
                actual = pair.render(t)
                assert np.array_equal(actual, prev if t < .5 else curr), ('cut', t)
    print('Static, uniform, hard cuts, phase endpoints and deterministic replay passed')


def translations(w=320, h=184):
    roi = np.s_[19:-19, 19:-19]
    stats = []
    for dx, dy in ((2, 0), (4, 0), (6, 0), (8, 0), (12, 0), (0, -4), (-4, 2), (4, 4), (-6, -4)):
        a, b = texture(w, h), texture(w, h, dx, dy)
        with Pair(a, b) as pair:
            row = []
            for t in (.25, .5, .75):
                out = pair.render(t)
                truth = texture(w, h, t*dx, t*dy)
                row.append(comparisons(a, b, out, truth, t, roi))
            flow = pair.flow[2:-2, 2:-2, :].astype(float)
            dv = (flow[..., :2]-128)/(8*np.maximum(flow[..., 2:3]/255, 1/255))
            v = np.median(dv, axis=(0, 1))
            conf = flow[..., 2].mean()/255
            stats.append(np.mean(row, axis=0))
            print('Pan (%3d,%3d)  nearest %.3f  blend %.3f  motion %.3f  median (%.2f,%.2f)  confidence %.3f' %
                  (dx, dy, *stats[-1], *v, conf))
            assert np.linalg.norm(v-[dx, dy]) < .35 and conf > .80
    scores = np.array(stats)
    assert np.all(scores[:, 2] < .25*scores[:, 0])
    assert np.all(scores[:, 2] < .95*scores[:, 1])
    return scores


def shapes(w=320, h=184):
    stats = []
    for bar in (False, True):
        for dx, dy in ((2, 0), (4, 0), (6, 0), (8, 0), (12, 0), (0, -4), (-4, 2), (4, 4)):
            a, b = rect(w, h, bar=bar), rect(w, h, dx, dy, bar)
            with Pair(a, b) as pair:
                row = []
                centers = []
                for t in (.25, .5, .75):
                    truth = rect(w, h, t*dx, t*dy, bar)
                    out = pair.render(t)
                    row.append(comparisons(a, b, out, truth, t, Ellipsis))
                    centers.append(np.linalg.norm(centroid(out)-centroid(truth)))
                stats.append(np.mean(row, axis=0))
                print('%s (%3d,%3d)  nearest %.3f  blend %.3f  motion %.3f  max position error %.3f' %
                      ('Bar' if bar else 'Box', dx, dy, *stats[-1], max(centers)))
                # The thin bar covers seven columns. Its tips are especially
                # sensitive to aperture ambiguity, so test its center as well
                # as the error over all pixels and all requested phases.
                assert max(centers) < (2 if bar else .8)
                assert stats[-1][2] < .80*min(stats[-1][:2])
    return np.array(stats)


def opposing():
    """Two independently moving layers, including a half-tile seam."""
    w, h = 329, 195

    def frame(t):
        a = texture(w, h, 6*t, 2*t)
        b = texture(w, h, -8*t, 0)[:, :, ::-1]
        return np.concatenate((a[:97], b[97:]), axis=0)

    a, b = frame(0), frame(1)
    with Pair(a, b) as pair:
        frames = [pair.render(t) for t in (.25, .5, .75)]
        for i, roi in enumerate((np.s_[18:80, 16:-16], np.s_[116:-18, 16:-16])):
            scores = [comparisons(a, b, out, frame(t), t, roi) for out, t in zip(frames, (.25, .5, .75))]
            v = np.mean(scores, axis=0)
            print('Opposing layer %d RMS %.3f %.3f %.3f' % (i, *v))
            assert v[2] < .5*min(v[:2])
        assert all((f.min() >= min(a.min(), b.min()) and f.max() <= max(a.max(), b.max())) for f in frames)
    # Reverse A and B and compare complementary phases.
    roi = np.s_[15:-15, 15:-15]
    with Pair(b, a) as pair:
        backward = [pair.render(t) for t in (.75, .5, .25)]
        reverse = [rms(forward[roi], back[roi]) for forward, back in zip(frames, backward)]
        print('Reverse-time residual RMS', *[round(x, 3) for x in reverse])
        # An exact half-phase tie picks the later endpoint in both directions
        # at occlusions. Off-midpoint phases must instead agree closely.
        assert max(reverse[0], reverse[2]) < 1


def occlusion():
    """A textured object behind a fixed high-contrast, opaque obstruction."""
    w, h = 321, 181
    x = w//2

    def frame(t):
        src = texture(w, h, 8*t, 0)
        src[:, x-14:x+15] = (252, 1, 5)
        return src

    a, b = frame(0), frame(1)
    with Pair(a, b) as pair:
        for t in (.125, .25, .4, .5, .6, .75, .875):
            out = pair.render(t)
            d = np.max(np.abs(out[:, x-14:x+15].astype(int)-a[:, x-14:x+15]), axis=-1)
            events = np.count_nonzero(d > 1)
            print('Occluder affected pixels at %.3f = %d (peak %d)' % (t, events, d.max()))
            assert events == 0, t
            assert not np.any((out[:, :x-21, 0] > 235) & (out[:, :x-21, 1] < 10)), t
            assert not np.any((out[:, x+22:, 0] > 235) & (out[:, x+22:, 1] < 10)), t


def cadence():
    """Numerical image accuracy at output-grid phases. This does not time a display."""
    from math import gcd
    w, h = 260, 148
    roi = np.s_[18:-18, 18:-18]
    for source_hz, target_hz in [(24, 60), (25, 60), (30, 60), (24, 120), (30, 120), (60, 120)]:
        rows = []
        step = source_hz//gcd(source_hz, target_hz)
        count = target_hz//gcd(source_hz, target_hz)
        per_input = step/count
        # Move 240 source pixels per second in a region with known analytic truth.
        delta = 240/source_hz
        for index in range(step):
            a = texture(w, h, delta*index)
            b = texture(w, h, delta*(index+1))
            with Pair(a, b) as pair:
                for t in [n*per_input-index for n in range(count) if int(n*per_input) == index]:
                    out = pair.render(t)
                    if t == 0:
                        assert np.array_equal(out, a)
                    else:
                        truth = texture(w, h, delta*(index+t))
                        rows.append(comparisons(a, b, out, truth, t, roi))
        score = np.mean(rows, axis=0)
        print('Output phases %d -> %d, %d intermediates, RMS %.3f %.3f %.3f' %
              (source_hz, target_hz, len(rows), *score))
        assert len(rows) == count-1 and score[2] < .25*min(score[:2])


def landscape():
    """Seeded, nonperiodic high-frequency material away from the simple pan charts."""
    results = []
    rng = np.random.default_rng(233)
    h, w = 218, 376
    noise = rng.normal(0, 1, (h+48, w+48)).astype(np.float32)
    value = np.zeros_like(noise)
    for i in range(4):
        noise = (noise*2+np.roll(noise, 1, 0)+np.roll(noise, -1, 0)+np.roll(noise, 1, 1)+np.roll(noise, -1, 1))/6
        value += noise/noise.std()
    value = np.clip(np.rint(value*11+128), 16, 235).astype(np.uint8)
    data = np.stack((value, np.roll(value, 5, 1), np.roll(value, 7, 0)), axis=2)

    def frame(dx, dy):
        return data[18-dy:18-dy+h, 18-dx:18-dx+w]

    roi = np.s_[16:-16, 16:-16]
    for dx, dy in ((2, 0), (4, 0), (6, 0), (8, 0), (12, 0), (0, -4), (-4, 2), (4, 4), (-6, -4), (4, -6)):
        a, b = frame(0, 0), frame(dx, dy)
        with Pair(a, b) as pair:
            out = pair.render(.5)
            truth = frame(dx//2, dy//2)
            row = comparisons(a, b, out, truth, .5, roi)
            print('Terrain (%3d,%3d)  nearest %.3f  blend %.3f  motion %.3f' % (dx, dy, *row))
            results.append(row)
            assert row[2] < min(row[:2])
    total = np.mean(results, axis=0)
    assert total[2] < .55*min(total[:2])
    # A difficult diagonal or a displacement beyond the search range can
    # legitimately fall back to a real frame. Check for unrelated artifacts.
    for dx, dy in ((10, 4), (8, 4), (0, 16)):
        a, b = frame(0, 0), frame(dx, dy)
        with Pair(a, b) as pair:
            out = pair.render(.5)
            row = comparisons(a, b, out, frame(dx//2, dy//2), .5, roi)
            fallback = np.mean(np.all(out[roi] == b[roi], axis=-1))
            print('Stress (%3d,%3d)  RMS %.3f %.3f %.3f  nearest pixels %.2f%%' %
                  (dx, dy, *row, 100*fallback))
            assert row[2] < 1.02*row[0]
            if dy == 16:
                assert fallback > .9
            else:
                assert row[2] < row[1]


def resolutions():
    for w, h, dx in ((1280, 720, 6), (1920, 1080, 8)):
        a, b = texture(w, h), texture(w, h, dx)
        with Pair(a, b) as pair:
            assert np.array_equal(pair.render(1), b)
            out = pair.render(.5)
            v = comparisons(a, b, out, texture(w, h, dx*.5), .5, np.s_[16:-16, 16:-16])
            print('Full-frame pan %dx%d midpoint RMS %.3f %.3f %.3f' % (w, h, *v))
            assert v[2] < .25*min(v[:2]), v


if __name__ == '__main__':
    print("RMS columns use nearest endpoint, linear blend, and motion interpolation")
    boundaries()
    translations()
    shapes()
    opposing()
    occlusion()
    cadence()
    landscape()
    resolutions()
    print('PASS %d flow and %d output draws' % tuple(draws))
