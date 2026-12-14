# Compressed-input luminance reconstruction

The hiroAiPlus function in QualityShader.java uses 1,036 learned coefficients.
Twenty signed features describe a 4 × 4 source neighborhood at the current
subpixel phase. Features include axial and diagonal derivatives, cell slopes,
and phase-dependent mixed derivatives. Two bias-free nonlinear layers have
32 and 12 units with activation x / sqrt(1 + x²). The scalar output adds to
a second-order estimate of luminance. A contrast gate and a ±0.11 residual
cap limit departures from the current corrected pixel. The caller controls
further blending and output bounds. The model needs neither external files
nor access to a network at playback.

The training program uses original simulated patterns. Of 322,000 patches,
138,000 use the previous generator's clean, noisy and reduced patterns.
Another 184,000 come from 16 moving mosaics, each of 12 frames. These include
curved edges, intersections, stripes and mixed textures with varying speeds
and contrasts. Area reduction by 2 or 3 and actual libx264 encoding at CRF
19, 26, 31 and 36 produce the degraded inputs. Training uses the clean
full-resolution luma as the reference. No device media enter this process.
The 54,000 optimization steps each draw a batch of 512 examples.

## Reproduction

Run from the source folder with Python, NumPy, FFmpeg with libx264 and the
Mesa EGL/GLES libraries used by the other shader tests.

```sh
python3 tests/plusai/learn.py /tmp/fit.glsl
python3 tests/plusai/verify.py /tmp/fit.glsl
python3 tests/plusai/verify.py
```

The last command extracts the deployed constants directly from the shader.
The training seed is fixed. Different encoder or math library builds may
yield different weights. The reference build used NumPy 2.3.5 and FFmpeg
7.1.6 with single-threaded encoding.

## Measurement scope

The verification program evaluates unseen seeds and compares the two
isolated model corrections when applied to the same bilinear sample. It
includes the individual contrast gates and caps of each function. These
measurements exclude the player's prior correction, final RGB limits,
additional enhancement, temporal processing and rendering speed.

| Synthetic input | Held-out samples | Previous RMS | New RMS |
| --- | ---: | ---: | ---: |
| Pattern generator | 24,576 | 8.0220 | 5.4173 |
| Encoded H.264 mosaics | 16,384 | 17.7200 | 15.8016 |

RMS is reported in 8-bit luma units. A separate numeric test evaluates
13,312 external-texture inferences at 2× and 3× phases and compares them
with NumPy. The Mesa maximum absolute error was below 0.000001 in
normalized luma using explicit interpolation to isolate arithmetic from
sampler precision. These results cannot predict the perceived improvement
on a particular video. The model may introduce spurious textures or
accentuate compression artifacts. It does not identify faces or infer
the true appearance of details missing from a recording.

## Full shader visibility check for 1.0.507

Using the 1.0.507 sources, run `python3 tests/plusai/visibility.py /path/to/china.jpg` with the
640 × 427 scikit-learn sample photograph of a roof. The fixture is not
distributed with the patch and was never used for training. Its SHA-256 is
`8378025ad2519d649d02e32bd98990db4ab572357d9f09841c2fbfbb4fefad29`.
The script transposes the input and moves a 360 × 640 crop by two pixels
per frame. It encodes ten frames at each compression level and uses
external textures to render the decoded frames at 1080 × 1920. Measurements
exclude the first frame. Base enables the established spatial and temporal
correction only. Standard uses both previous reconstruction options. Strong
and Maximum enable both new options and can access up to four prior outputs.
All tests request full restoration, with no interpolation or face tracking.

| Mean share of pixels changing by at least 4 luma codes versus Base | CRF 26 | CRF 35 |
| --- | ---: | ---: |
| Standard | 8.35% | 7.79% |
| Strong | 36.64% | 33.09% |
| Maximum | 38.74% | 35.12% |

The direct comparison of Standard against Maximum changed at least four
luma codes in 36.39% and 33.08% of pixels for CRF 26 and 35 respectively.
This quantifies the size of the change on one moving photograph. Stronger
changes can include halos, emphasized texture or noise.
