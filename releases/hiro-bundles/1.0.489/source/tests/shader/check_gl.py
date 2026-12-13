"""Test actual QualityGl vertex and QualityShader fragment using check_shader.py.
Usage: python3 check_gl.py path/to/check_shader.py QualityGl.java QualityShader.java
"""
import ctypes as C
import importlib.util
import json
from pathlib import Path
import re
import sys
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
assert m.maxabs(a-b)<3e-6
print("PASS actual worker matrix vertex and both fragment variants")
