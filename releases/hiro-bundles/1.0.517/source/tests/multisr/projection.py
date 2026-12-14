#!/usr/bin/env python3
"""Check spatial registration of evolving real output history using external EGLImage.

Use a square lattice so all eight poses retain identical inverse scale uniforms.
Only the vertex UV mapping changes. The production fragment is unmodified.
"""
from pathlib import Path
import sys
import numpy as np

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "shader"))
import check_shader as g

g.vs = g.vs.replace("void main()", "uniform highp int uPose;\nvoid main()").replace(
    "gl_Position =", """
    if ((uPose&1)!=0) vUv=vUv.yx;
    if ((uPose&2)!=0) vUv.x=1.0-vUv.x;
    if ((uPose&4)!=0) vUv.y=1.0-vUv.y;
    gl_Position =""")
program = g.programs[g.EXT] = g.program(g.fs)
pose_loc = g.uni(program, b'uPose')
assert pose_loc >= 0 and g.uni(program, b'uMultiSr') >= 0
size = 64
y, x = np.indices((size, size))
signal = [g.rgba(np.rint(130 + 65*np.sin(1.21*(x-i*.5)+.089*y)
                          + 36*np.cos(.22*x-1.43*(y-i*.33)))) for i in range(5)]
noise = g.rgba(np.random.default_rng(982).integers(0, 256, (size,size)))
cut = g.rgba(np.full_like(x, 22))


def render(pose, out, frames, multi):
    g.gl.glUseProgram(program)
    g.gl.glUniform1i(pose_loc, pose)
    values = []
    with g.History(out) as history:
        for frame in frames:
            rgb = g.draw(frame, out, 1., g.EXT, history=history,
                         unorm=True, restore=1., multi=multi)
            pix = rgb[...,0]*255
            if pose & 1:
                pix = pix.T
            if pose & 2:
                pix = pix[:,::-1]
            if pose & 4:
                pix = pix[::-1,:]
            values.append(pix)
    return np.array(values)


for scale in (1.25, 1.5, 2., 2.5, 3.):
    out = (round(size*scale),)*2
    ref = render(0,out,signal,True)
    base = render(0,out,signal,False)
    gain = g.rms(ref-base)
    assert gain > .05 and np.array_equal(base[0], ref[0])
    worst = 0.
    for pose in range(8):
        diff = render(pose,out,signal,True) - ref
        worst = max(worst,g.rms(diff))
        static = [noise,noise,cut]
        assert np.array_equal(render(pose,out,static,True),render(pose,out,static,False))
    print('%.2fx effect RMS %.5f, maximum pose RMS %.5f' % (scale,gain,worst))
    assert worst < .10 and worst < .5*gain
print('PASS external EGLImage 8 poses × 5 scales, motion, static texture, abrupt cut')
