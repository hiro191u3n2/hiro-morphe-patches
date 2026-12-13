# Hiro 1.0.491 · MX Player Pro 1.93.4 (2001002584)

Apply the latest bundle to the original split package using the same signing key as before. This release updates the existing HW+の画質設定とGPU輪郭補正（S26 Ultra） item. The previous toolbar, display rate and other playback options remain independent.

## Playback controls

On SM-S948 phones running API 36 or newer, choose HW+ and 画質設定. Automatic correction is enabled by default on eligible clips. The separate アニメ向け補正（等倍・拡大時） checkbox enhances line art and smooths flat colors at native or enlarged size. It defaults to off. Two booleans remember these choices. The extension stores no file paths or playback history. Use 直接出力に戻す for comparison. 自動補正をオフ disables automatic correction for subsequent playback.

During correction the dialog shows an on-demand snapshot. GPU出力 reports successful EGL swaps over a rolling window of at most two seconds. 間引き推定 counts extra SurfaceTexture callbacks merged before a draw. Neither number measures panel presentation or exact decoder drops. Samples are invalidated on seek. The snapshot can show the last reading when paused.

## Processing

- Eligibility remains limited to confirmed clear local video with progressive AVC or HEVC Main, 8-bit 4:2:0, known BT.709 SDR and range, square pixels, no rotation, up to 3840 × 2160 and 60 fps after playback-speed adjustment. Reduction is limited to a factor of three per axis. HDR, 10-bit, unknown, protected, PiP and power-saving cases retain direct playback.
- Full processing uses Lanczos2 luminance reconstruction for enlargement, directional interpolation and bounded local sharpening. Native-size and enlargement paths include edge-guided refinement of the decoded RGB color residuals, spatial dark-noise reduction, mild filtering of weak grid steps and edge ripples, and spatially balanced dithering. These operate after external-texture conversion and have no access to the original chroma planes. Reduction uses a separate area and tent filter.
- A single reusable RGB8 texture holds the previous corrected frame. A guarded history blend reduces noise and flicker in stable regions. Direct output remains available. Discontinuities, motion, timing uncertainty and crop changes suppress stale samples. Both seek requests and acknowledgments invalidate history, including when the other seek and diagnosis selections are enabled. Memory pressure or copy errors can disable history for the session.
- The first automatic eligibility check is scheduled after 96 ms, previously 420 ms. There are bounded retries for late view or decoder readiness. This interval excludes the probe, shader setup and actual first frame.
- The high, balanced and light tiers respond to sustained backlog and Android thermal status. Lower tiers omit history and use less work for magnification. Recovery requires stable timing. Persistent serious overload, severe heat and GPU errors can revert to direct playback. The full path takes additional GPU time and texture memory. Adaptive tiers can trade detail for smoother playback.

## Rebuild

Use JDK 21 with JAVA_HOME set, Python 3, Bash, unzip and the following three inputs in the tools directory.

| File | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | 2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce |
| r8.jar (8.13.17) | d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74 |
| android.jar (API 37.0 r2) | bf1b4387cc7ca94fc6ef684f040d9d16fbf16248e181819f020736ea2053f177 |

Run from this directory.

    bash build.sh /path/to/Hiro_Morphe_Patches_v1.0.490.mpp /path/to/tools /path/to/new.mpp 2026-12-13T10:32:16

The expected output is 49,951,422 bytes with SHA-256 b78875c10d263c96d6536bba6f26d1ed0e4d8420773ee7df7a3ceea75ba7c759. Two builds and delta reconstruction produced identical files. The build verified 789 unchanged provider classes. All eight other MX playback payloads match 1.0.490.

## Verification

Use the offline JUnit and Robolectric tools with libs, compile/android-all.jar and sdk for APIs 36 and 37. For DEX tests, supply an APK patched with all MX selections. Shader tests use Mesa EGL and GLES.

    bash tests/loadextra/run.sh
    bash tests/metaextra/run.sh /path/to/robolectric-tools
    bash tests/entryextra/run.sh /path/to/robolectric-tools
    bash tests/fitextra/run.sh /path/to/provider.jar /path/to/new.mpp /path/to/all.apk --patched
    bash tests/rgbextra/android.sh /path/to/robolectric-tools runtime/QualityRgb.java
    bash tests/rgbextra/dex.sh /path/to/provider.jar /path/to/all.apk
    python3 tests/session/run.py quality/Quality.java
    python3 tests/shader/test_lifecycle.py quality/QualityGl.java quality/QualityShader.java
    python3 tests/shader/check_gl.py tests/shader/check_shader.py quality/QualityGl.java quality/QualityShader.java
    bash tests/entryextra/dex.sh /path/to/provider.jar /path/to/all.apk

All 13 profiles in tests.json passed. They cover the older and current bundles, both default and full selections, all nonempty subsets of Q (GPU), R (RGB) and Z (fit), plus the other ten selections without GPU. The latter produced byte-identical output across releases. For equivalent selections all 19 native libraries matched. The six new GPU-enabled builds passed all 18 method and call-site checks.

There were 374 simulated session checks, 21,173 load-controller assertions over 21,052 synthetic swaps, and 52 Android framework tests across APIs 36 and 37. Rendering was tested with 596 draws on Mesa llvmpipe, using regular and external textures including RGB8 history feedback.

### Synthetic image results

Values use 8-bit code units. Lower is better for the listed error and variation measures. Each row is one specific chart, not a general playback score.

| Test | Reference | New |
| --- | --- | --- |
| 720 to 1080 diagonal texture RMS error | 5.691 in 1.0.490 | 5.650 |
| UHD to 1440 alias RMS | 14.935 in 1.0.490 | 13.627 |
| Steepest average three-code staircase transition | 1.266 in 1.0.490 | 1.172 |
| Moving diagonal RMS without history | 1.783 in 1.0.490 | 1.798 |
| First native ripple test RMS | 1.573 in 1.0.490 | 1.578 |
| Dark noise RMS at level 26 | 1.582 without history | 1.060 with history |
| Stationary edge frame delta RMS | 2.739 without history | 1.190 with history |
| Flat color noise RMS | 1.817 in standard mode | 1.278 in anime mode |
| Grid step in a flat region | 8.000 input | 4.640 |
| Chroma edge residual | 12.021 input | 7.431 |

The history test found no residual pixels on the moving-rectangle fixture or the hard cuts. A moving diagonal without history and one native ripple orientation had slightly more error than in 1.0.490. The actual Galaxy hardware decoder and display path, startup time, battery cost, heat and sustained frame rate have not been measured.
