"""Test actual QualityGl vertex and QualityShader fragment using check_shader.py.
Usage: python3 check_gl.py path/to/check_shader.py QualityGl.java QualityShader.java
"""
import ctypes as C
import importlib.util
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import numpy as np
sys.dont_write_bytecode = True

script, vertex, fragment = sys.argv[1:]
spec = importlib.util.spec_from_file_location("shader", script)
m = importlib.util.module_from_spec(spec)
sys.argv = [script,fragment]
spec.loader.exec_module(m)
parts = re.findall(r'^\s*(".*")\s*[+;]\s*$',Path(vertex).read_text().split('private static final String VERTEX =')[1].split('private EGLDisplay')[0], re.M)
m.vs = ''.join(json.loads(part) for part in parts)
assert m.vs.startswith("#version 300 es\n") and "uTransform" in m.vs
assert m.EXT in m.programs
m.programs[m.EXT] = m.program(m.fs)
m.programs[m.T] = m.program(m.regular)
base4 = m.uni4
matrix = m.api(m.gl, 'glUniformMatrix4fv', None, m.I,m.I,m.U,m.V)

def rect_or_bounds(loc,x0,y0,x1,y1):
    if loc != -1:
        base4(loc,x0,y0,x1,y1)
        return
    p = m.I()
    m.gl.glGetIntegerv(0x8B8D,C.byref(p))
    transform = m.uni(p.value,b'uTransform')
    assert transform >= 0
    mat = (m.F*16)(x1-x0,0,0,0, 0,y1-y0,0,0, 0,0,1,0, x0,y0,0,1)
    matrix(transform,1,0,C.byref(mat))

m.uni4 = rect_or_bounds
a,b = m.check(m.T),m.check(m.EXT)
assert a == b
print("PASS actual worker matrix vertex and both fragment variants")

# Obtain the exact HLG variant from Java, including the production defines.
with tempfile.TemporaryDirectory() as work:
    driver = Path(work) / 'HlgProbe.java'
    driver.write_text('''import app.hiro.mxplay.QualityShader;
public class HlgProbe {
    public static void main(String[] args) {
        if (QualityShader.fragment(false)!=QualityShader.FRAGMENT) throw new AssertionError();
        System.out.print(QualityShader.fragment(true));
    }
}
''')
    subprocess.run(['javac','-proc:none','-d',work,fragment,str(driver)],check=True)
    hlg = subprocess.check_output(['java','-cp',work,'HlgProbe'],text=True)
assert '#define HIRO_HLG' in hlg
assert '0.2627, 0.6780, 0.0593' in hlg


def check_hlg(kind):
    src = hlg
    if kind == m.T:
        src = src.replace('#extension GL_OES_EGL_image_external_essl3 : require\n', '').replace('samplerExternalOES','sampler2D')
    p = m.programs[kind] = m.program(src)
    for name in 'uVideo uHistory uUseHistory uTier uAnime uTexel uBounds uRatio uStrength uTransform'.split():
        assert m.uni(p,name.encode())>=0, name
    def render(rgb, strength=.35, scale=1, **kw):
        h,w = rgb.shape[:2]
        return m.draw(rgb,(w*scale,h*scale),strength,kind,ten=True,**kw)
    # Steep, unfiltered primary ramps must retain every input code.
    codes = np.arange(1024,dtype=np.int32)
    ramp = np.stack((codes,1023-codes,codes),axis=-1)[None,:,:]
    assert np.array_equal(render(ramp,0),ramp)
    neutral = np.broadcast_to(codes[None,:,None],(4,1024,3))
    assert np.array_equal(render(neutral),neutral)
    with m.History((1024,4),ten=True) as history:
        assert np.array_equal(render(neutral,history=history),neutral)
        assert np.array_equal(render(neutral,history=history),neutral)
    colors = np.array([[0,0,0],[1023,1023,1023],[1023,0,0],[0,1023,0],[0,0,1023],
                       [19,377,882],[981,745,112],[381,382,383]],np.int32)
    steps = np.repeat(colors,8,axis=0)[None,:,:]
    assert np.array_equal(render(steps),steps)
    # An isolated transition must be sharper, yet stay inside the 5-tap
    # envelope. The source has fixed R'-G' and G'-B' differences.
    line = np.array([190,190,190,220,332,459,492,492,492])
    patch = np.broadcast_to(line[None,:,None]+[39,0,-27],(8,len(line),3))
    stack = np.stack((patch,np.roll(patch,1,1),np.roll(patch,-1,1)))
    detail=[]
    for tier in (0,1,2):
        result = render(patch,tier=tier)
        change = result-patch
        assert np.all(result>=stack.min(0)) and np.all(result<=stack.max(0))
        assert np.all(change==change[:,:,:1])
        assert 0 < np.abs(change).max() <= 12
        assert (result[0,5,1]-result[0,3,1]) > line[5]-line[3]
        detail.append(int(np.abs(change).max()))
        # The same edge near the upper end of the HLG curve receives less gain.
        highlight = patch+490
        assert np.abs(render(highlight,tier=tier)-highlight).max() <= detail[-1]
    for enabled in (False,True):
        enlarged=render(patch,.95,scale=2,anime=enabled)
        assert np.all(enlarged>=patch.min((0,1))) and np.all(enlarged<=patch.max((0,1)))
        assert np.array_equal(enlarged,render(patch,.95,scale=2,anime=enabled,restore=1))
    return detail


detail=check_hlg(m.T)
assert check_hlg(m.EXT)==detail
print('PASS BT.2020 HLG RGB10_A2 OES and 2D, 1024 codes, temporal precision, sharp edges, maximum per-tier change',detail)
