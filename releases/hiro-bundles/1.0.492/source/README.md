# Hiro 1.0.492 · MX Player Pro 1.93.4 (2001002584)

Reapply the existing HW+の画質設定とGPU輪郭補正（S26 Ultra） patch to the original split package. Keep the signing key used for the previous installation. Other playback and toolbar selections remain independent.

## Controls

On SM-S948 devices running API 36 or later, open HW+ → 画質設定 during playback. Automatic correction is enabled by default for eligible video. フレーム補間 is an experimental feature. It starts off. Select 60 fps for the first trial or 120 fps to request a higher output rate. The app stores the choice and the independent automatic and anime switches. It stores no clip name or playback history for interpolation. Switch to オフ to keep the existing correction with no interpolation. Use 直接出力に戻す to compare against direct playback.

The motion target is a request. The app checks modes at the current resolution and can limit the target to 60 or disable it. The decoder speed, audio clock and system display settings stay unchanged. The on-demand GPU出力 reading measures successful EGL swaps over a rolling window of up to two seconds. 生成 counts submitted intermediate frames, including any regions that use an original pixel. 見送り counts canceled synthetic positions. These measurements cannot tell how many distinct frames the display showed.

## Eligibility and tradeoffs

- Only eligible clear local progressive AVC or HEVC Main with confirmed 8-bit 4:2:0, BT.709 SDR, known range, square pixels, no rotation, at most 3840 × 2160, and at most threefold reduction per axis can enter correction. HDR, 10-bit, protected content, unknown color, PiP and power saving keep direct playback.
- Motion interpolation requires roughly 20 to 60 fps after playback speed adjustment. It skips targets within 2% of the input rate or lower. For example, at 60 fps input choose 120 fps if available. Fractional 1000/1001 rates retain their nominal ratio. At 24 to 60 the schedule alternates two and three positions per pair. The last position of each complete pair shows the actual corrected source.
- The renderer needs both source images. Video may lag audio by roughly one source interval plus device and presentation delays. Fast pans, complex patterns, overlays and occlusions can cause artifacts or little improvement. Select off if motion or sync looks worse. GPU workload, heat, memory and power use can rise significantly, especially with large output surfaces.
- On unstable timing, seek, crop, color, speed or setting changes the worker drops pending interpolation and reseeds from actual frames. Repeated missed deadlines and thermal stress lower or disable interpolation. The worker can retry after sustained recovery. Setup or rendering failures in the optional passes disable them for that session. The ordinary correction path has its own load and direct-playback fallback.
- Two reusable RGBA8 render targets hold the spatially corrected images. A third, at one texel per 8 × 8 output tile, stores a sparse motion field and confidence. Candidate search is bounded at 15 pixels per axis at output resolution. The final shader warps the two images and rejects unreliable correspondences in favor of the temporally closer source. An output from this step never becomes the next source. The previous single-frame temporal denoiser runs only outside interpolation. The existing spatial correction and anime option remain available.
- No Galaxy S26 Ultra hardware playback, battery, sustained frame rate, temperature or end-to-end audio synchronization measurement was available. Host tests establish control behavior and pixel results on specific fixtures.

## Rebuild

Use JDK 21 with JAVA_HOME set, Python 3, Bash, unzip and the following three inputs in the tools directory.

| File | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | 2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce |
| r8.jar (8.13.17) | d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74 |
| android.jar (API 37.0 r2) | bf1b4387cc7ca94fc6ef684f040d9d16fbf16248e181819f020736ea2053f177 |

Run from this directory.

    bash build.sh /path/to/Hiro_Morphe_Patches_v1.0.491.mpp /path/to/tools /path/to/new.mpp 2026-12-13T10:58:33

The expected output is 49,979,130 bytes with SHA-256 b24237f393128e036a3add5d618505ee097a44db85428a61248f598cc1442cfd. The two release builds and the delta reconstruction matched. The build verified 789 unchanged provider classes.

## Verification

Use the offline JUnit and Robolectric tools with libs, compile/android-all.jar and sdk for APIs 36 and 37. For DEX tests, supply an APK patched with all MX selections. Shader tests use Mesa EGL and GLES on Linux. The motion FBO test calls the driver through the JDK 21 preview foreign function API.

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

    bash tests/clockextra/run.sh
    python3 tests/shader/check_motion.py quality/QualityMotionShader.java
    bash tests/motionextra/run.sh

All 13 application profiles in tests.json passed, including the previous and current default and full selections, plus every nonempty combination of GPU correction, RGB and fit. The other ten options without the modified patch produced identical APK bytes across releases. All 19 native libraries matched for equivalent selections.

The timing model ran 167,683 source intervals with 428,826 scheduled outputs. Host checks include 423 session checks, 24 settings and entry tests, 22 eligibility tests, and 21,173 load-controller checks. The GL lifecycle test covers deadline misses, thermal changes, recovery, cancellation, shader problems and swap failure. The existing correction shaders completed 596 draws on Mesa.

### Interpolation fixtures

The motion test ran 62 vector-field draws and 199 output draws. The table gives RGB root mean square error in 8-bit code units against known midpoints. The two pan tests exclude a 16-pixel border. These fixtures include a displacement outside the motion search to show its limit.

| Synthetic motion | Repeat nearest | Linear blend | Motion |
| --- | ---: | ---: | ---: |
| 1280 × 720 pan by 6 px | 30.444 | 15.450 | 0.000 |
| 1920 × 1080 pan by 8 px | 39.036 | 24.746 | 0.000 |
| Detailed texture shifted by (10, 4) | 59.691 | 51.703 | 40.584 |
| Detailed texture shifted by (0, 16) | 59.693 | 51.649 | 59.658 |

For the last case 99.90% of pixels match the nearest source. The separate Java GL integration test used real external textures on Mesa. It checked endpoint equality, midpoint error, texture reuse, reset, deliberate framebuffer failure, spatial fallback, state restoration and release.
