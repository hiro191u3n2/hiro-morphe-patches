#!/usr/bin/env python3
"""Run with python3 tests/shader/orientation.py from the source root.

Requires JDK 21, Python 3, NumPy and the Mesa EGL/GLES libraries used by
check_shader.py. Feed the Java worker's actual output geometry to its original
shaders, then check the full-size RGBA8 output against a CPU orientation map.
This fixture covers orientation and size, not the device's decoder or panel.
"""
import ast
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile

import numpy as np

HERE = Path(__file__).resolve().parent
QUALITY = HERE.parents[1] / "quality"
DRIVER = """
package app.hiro.mxplay;
import android.opengl.EGL14;
import android.opengl.GLES30;
import java.util.Arrays;

public class GeometryProbe {
    public static void main(String[] args) {
        for (int w : new int[]{3840,2160}) for (int turn : new int[]{0,90,180,270}) {
            int h = 6000-w;
            boolean swap = turn==90 || turn==270;
            EGL14.width = swap ? h : w;
            EGL14.height = swap ? w : h;
            QualityGl gl = new QualityGl();
            gl.layout(turn,EGL14.width,EGL14.height);
            gl.cadence(30);
            android.view.Surface s = gl.open(TestGl.output,w,h,TestGl.handler,
                    ()->{throw new AssertionError();},()->{});
            TestGl.pump(gl,s,1,1,0,0,33);
            float[] uv = GLES30.lastUV.clone();
            float[] params = {GLES30.dx,GLES30.dy,GLES30.rx,GLES30.ry,GLES30.gain,
                    GLES30.x0,GLES30.y0,GLES30.x1,GLES30.y1};
            // Simulate a producer that applied this turn before delivery.
            // The second delivery must have the same final sampling matrix.
            s.t.producer=uv.clone();
            TestGl.pump(gl,s,1,1,0,0,33);
            assert Arrays.equals(uv,GLES30.lastUV);
            java.lang.System.out.println("["+w+","+h+","+turn+","+Arrays.toString(uv)+","+
                    Arrays.toString(params)+"]");
            TestGl.stop(gl,s);
        }
    }
}
"""


def geometry():
    # Reuse the Android fakes without executing the full lifecycle suite.
    tree = ast.parse((HERE / "test_lifecycle.py").read_text())
    fakes = next(ast.literal_eval(stmt.value) for stmt in tree.body
                 if isinstance(stmt, ast.Assign) and getattr(stmt.targets[0], "id", "") == "sources")
    with tempfile.TemporaryDirectory() as work:
        root = Path(work)
        for name, body in fakes.items():
            package, cls = name.rsplit(".", 1)
            (root / (cls + ".java")).write_text(
                "package " + package + "; public class " + cls + " {\n" + body + "\n}\n")
        (root / "GeometryProbe.java").write_text(DRIVER)
        files = list(root.glob("*.java"))
        files.extend(QUALITY / ("Quality" + part + ".java")
                     for part in ["Gl", "Shader", "Load", "Motion", "MotionShader", "Clock", "Meter"])
        subprocess.run(["javac", "--release", "11", "-d", root, *files], check=True)
        rows = subprocess.check_output(["java", "-ea", "-cp", root, "app.hiro.mxplay.GeometryProbe"],
                                       text=True)
        return [json.loads(line) for line in rows.splitlines() if line.startswith("[") and line.endswith("]")]


def main():
    cases = geometry()
    assert len(cases) == 8
    sys.dont_write_bytecode = True
    import check_shader as gl
    source = (QUALITY / "QualityGl.java").read_text()
    text = source.split("private static final String VERTEX =")[1].split("private EGLDisplay")[0]
    gl.vs = "".join(json.loads(s) for s in re.findall(r'^\s*(".*")\s*[+;]\s*$', text, re.M))
    program = gl.programs[gl.EXT] = gl.program(gl.fs)
    location = gl.uni(program, b"uTransform")
    assert location >= 0
    matrix = gl.api(gl.gl, "glUniformMatrix4fv", None, gl.I, gl.I, gl.U, gl.V)
    gl.gl.glUseProgram(program)
    levels = np.array([[16, 64, 128, 192], [224, 180, 125, 60]], dtype=np.uint8)
    for w, h, angle, coeffs, params in cases:
        dx, dy, rx, ry, gain, *bounds = params
        assert abs(dx*w-1) < 1e-6 and abs(dy*h-1) < 1e-6
        assert abs(rx-1) < 1e-6 and abs(ry-1) < 1e-6
        matrix(location, 1, 0, (gl.F*16)(*coeffs))
        pixels = np.repeat(np.repeat(levels, h//2, axis=0), w//4, axis=1)
        expected = np.rot90(pixels, -angle//90)
        oh, ow = expected.shape
        # The production vertex shader uses uTransform. The helper's uRect
        # influences only the scale uniforms when that shader is bound.
        output = gl.draw(gl.rgba(pixels), (ow, oh), gain, kind=gl.EXT, bounds=bounds,
                         rect=(0, 0, rx*ow/w, ry*oh/h), unorm=True)
        actual = np.rint(output[::-1, :, 0]*255).astype(np.int16)
        delta = np.abs(actual-expected)
        print(f"{w}x{h}, {angle:3d} degrees -> {ow}x{oh}, max luma error {delta.max()}")
        # Rounding and local edge processing can move a boundary by one code.
        assert delta.max() <= 1
        del output, actual, delta
    print("PASS full-resolution GL orientation, 8 external-texture draws")


if __name__ == "__main__":
    main()
