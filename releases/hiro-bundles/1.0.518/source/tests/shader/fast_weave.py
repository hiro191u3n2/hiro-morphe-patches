"""Exercise the production GLES3 shaders on 31 fast translations with seed 343.

Run from source with python3 tests/shader/fast_weave.py. Pass the path to
a previous QualityMotionShader.java as the only argument to report its
reference result. Uses the same analytic material as weave_motion.py but
different translations, pattern orientations and intermediate phases.
"""
import sys
import numpy as np

sys.dont_write_bytecode = True
if len(sys.argv) > 2:
    raise SystemExit(__doc__)
from check_motion import Pair, rms
from weave_motion import ROI, W, motif


def sweep():
    rng = np.random.default_rng(343)
    samples = []
    overlay_peak = 0
    for index in range(31):
        angle = rng.uniform(0, np.pi)
        pitch = rng.uniform(4.5, 9.5)
        heading = rng.uniform(-np.pi, np.pi)
        dx, dy = rng.uniform(6.25, 11.75) * np.array([np.cos(heading), np.sin(heading)])
        overlay = index % 3 == 0
        phase = (.35, .50, .65)[index % 3]

        def frame(t):
            return motif(angle, pitch, dx, dy, t, overlay)

        a, b = frame(0), frame(1)
        reference = frame(phase)
        nearest = a if phase < .5 else b
        with Pair(a, b) as pair:
            out = pair.render(phase)
        if overlay:
            strip = np.s_[:, W//2-9:W//2+9]
            drift = np.max(np.abs(out[strip].astype(np.int16) - a[strip]))
            overlay_peak = max(overlay_peak, int(drift))
        samples.append((rms(out[ROI], reference[ROI]), rms(nearest[ROI], reference[ROI])))

    # Give each translation equal weight by averaging per-image RGB RMS.
    error, fallback = np.mean(samples, axis=0)
    print(f'{len(samples)} fast translations, mean RMS {error:.4f}, '
          f'nearest {fallback:.4f}, static overlay peak {overlay_peak}')
    assert error < fallback
    assert overlay_peak <= 1, "Moving detail leaked into the stationary overlay"
    if len(sys.argv) == 1:
        # The 1.0.515 baseline measured 33.564 on this sweep.
        assert error < 32.8, "Fast oblique motion regression"
    print('PASS fast weave and stationary overlay')


if __name__ == '__main__':
    sweep()
