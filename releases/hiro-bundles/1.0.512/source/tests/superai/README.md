# Experimental single-frame luminance reconstruction

The player runs a small learned residual model in the existing SDR fragment
shader. It shares four axial luma differences with spatial restoration and
reads the four corners of one source cell. It uses 12 signed inputs built
from slopes, second differences and the subpixel phase. The same 16 hidden
units and scalar output run at every output pixel, with 208 fitted weights.
The activation is `x / sqrt(1 + x*x)`. Zero bias preserves the sign change
under contrast reversal. The model predicts the missing luminance relative
to a bilinear sample and a phase-dependent second-order approximation.
The shader subtracts the detail already present in the normal corrected
output. It then attenuates the correction in low-contrast regions and caps
its absolute value at 0.035 in normalized units. The surrounding shader
also clips the combined correction to the local RGB envelope.

Inference uses no device-side learning, frame upload, network request,
external model file, or separate inference runtime. The program is trained
on synthetic patterns. It can accentuate spurious detail in aliased,
compressed or noisy video. No recovery of lost real-world detail is assumed.

## Reproduction

From the MX source folder, run these commands with Python 3 and NumPy.
The verification programs also require the Mesa EGL/GLES setup used by the
other shader tests.

```sh
python3 tests/superai/train.py model.glsl
python3 tests/superai/verify.py
python3 tests/shader/super.py
```

Training uses a fixed seed, 132,000 original synthetic patches and 14,700
minibatches. The targets include oblique edges, thin curved strokes, waves,
intersections and mixed textures. Inputs are 4 × 4 low-resolution patches
produced by a combination of 2× or 3× area reduction, variable sampling
footprints, quantization and light noise. The optimizer fits a clipped
residual loss. The generated GLSL includes preprocessing, hidden weights and
the final gate. Its constants are already embedded in QualityShader.java.
Retraining is optional. Two runs with NumPy 2.3.5 on the build host produced
identical shader text. Different math libraries can change the learned values.

## What the checks measure

A separate seed produces 24,576 held-out samples from the same six pattern
families. On this set the raw estimator had a luminance RMSE of 5.746 in 8-bit
units, compared with 8.802 for the second-order approximation and 12.274
for bilinear interpolation. This checks model fitting before output limits.
It does not measure a perceptual gain during playback.

The numerical check reads the embedded matrices and compares 13,312 GLES
external-texture inferences with the NumPy calculation, including the
contrast gate and residual limit. The separate full shader test evaluates
the actual corrected output against high-resolution reference clips. These
tests do not estimate sustained frame rate, temperature or phone GPU latency.
