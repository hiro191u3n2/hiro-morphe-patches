# Hiro 1.0.490 · MX Player Pro 1.93.4 (2001002584)

Reapply to the original split package using your existing signing key. Only the existing HW+の画質設定とGPU輪郭補正（S26 Ultra） selection has changed. This replaces the previous manual-only behavior. All other playback selections, including the top bar, fit and RGB settings, are unchanged.

## Playback

Eligible local clips start with automatic correction enabled on the Galaxy S26 Ultra (SM-S948 family, API 36+). During playback open HW+ and 画質設定. Use 直接出力に戻す for comparison, 自動補正をオフ to persistently disable automatic correction, or 今回だけ補正 to try the current video without changing the preference. Only a boolean is saved. There is no playback history or remote lookup in this extension.

The probe runs off the UI thread for local files and MediaStore video items. It checks for unencrypted, progressive AVC or HEVC Main with square pixels, 8-bit 4:2:0, BT.709 SDR and an identified range. Limits are 3840 × 2160, a playback-speed-adjusted 60 fps and a reduction ratio no greater than three. HEVC identification requires Android Annex B codec configuration data. Uncertain, rotated, HDR, 10-bit, secure, PiP and power-saving cases use direct playback. Thermal events, prolonged processing backlog or rendering errors can stop the GPU session. The backlog heuristic is not a dropped-frame counter.

HW+ remains responsible for decoding. A separate EGL surface is shown after the first successful swap. Magnification uses a normalized Lanczos2 luminance kernel and diagonal interpolation. At native size or above, the shader adapts contrast enhancement to content and scale, limits ringing, suppresses small oscillations near edges and uses mild debanding with spatially stable dither. Reduction uses a separate positive-weight area and tent filter with four paired linear reads over a 4 × 4 footprint. There is no frame synthesis, HDR conversion or AI processing. The extra rendering pass can increase GPU load and energy use.

## Rebuild

Use JDK 21 with JAVA_HOME set, Python 3, Bash, unzip and the following three inputs in the tools directory.

| File | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | 2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce |
| r8.jar (8.13.17) | d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74 |
| android.jar (API 37.0 r2) | bf1b4387cc7ca94fc6ef684f040d9d16fbf16248e181819f020736ea2053f177 |

Run from this directory.

    bash build.sh /path/to/Hiro_Morphe_Patches_v1.0.489.mpp /path/to/tools /path/to/new.mpp 2026-12-13T09:54:12

The expected output is 49,935,083 bytes with SHA-256 78ffac6ee4badcef7cbcbedd0d9bff8a86b3c74e4943a926c47b1dd14d673667. Two builds and delta reconstruction produced identical files. The build verified 789 unchanged provider classes. Eight other MX playback payloads still match 1.0.489.

## Verification

Use the offline JUnit and Robolectric tools with libs, compile/android-all.jar and sdk for APIs 36 and 37. For DEX tests, supply an APK patched with all MX selections. Shader tests use Mesa EGL and GLES.

    bash tests/metaextra/run.sh /path/to/robolectric-tools
    bash tests/entryextra/run.sh /path/to/robolectric-tools
    bash tests/fitextra/run.sh /path/to/provider.jar /path/to/new.mpp /path/to/all.apk --patched
    bash tests/rgbextra/android.sh /path/to/robolectric-tools runtime/QualityRgb.java
    bash tests/rgbextra/dex.sh /path/to/provider.jar /path/to/all.apk
    python3 tests/session/run.py quality/Quality.java
    python3 tests/shader/test_lifecycle.py quality/QualityGl.java quality/QualityShader.java
    python3 tests/shader/check_gl.py tests/shader/check_shader.py quality/QualityGl.java quality/QualityShader.java

    bash tests/entryextra/dex.sh /path/to/provider.jar /path/to/all.apk

The 13 profiles in tests.json cover both releases, default and full selections, all nonempty subsets of Q (GPU), R (RGB) and Z (fit), and the other ten selections together without GPU. The latter produced identical output across releases. All 19 native libraries matched for equivalent selections. The six new GPU-enabled builds passed method and call-site checks for all 16 hooks.

Results include 346 simulated session checks and 50 Android framework tests across API 36 and 37. On Mesa llvmpipe, 262 draws covered regular and external textures, bounds, clipping, gradients, moving diagonals and ripple suppression. On a synthetic 3840 × 2160 grating reduced to 2560 × 1440, the RMS alias measurement changed from 36.119 for linear interpolation to 14.935 with the new filter. The low-frequency contrast measurement changed from 67.188 to 66.472. At 1280 × 720 enlarged to 1920 × 1080, synthetic diagonal texture RMS error changed from 7.642 to 5.691 codes. These are test chart measurements only. The physical Galaxy decoder handoff, visual results, power use, frame timing and sustained playback still require device testing.
