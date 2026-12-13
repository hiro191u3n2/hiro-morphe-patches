# Hiro 1.0.489 · MX Player Pro 1.93.4 (2001002584)

Use the original split package and the same signing key as before. Three new independent Manager selections are enabled by default. Video processing requires a separate opt-in for each video. The previous toolbar and playback options remain available.

## Playback

- **Quality** adds 画質設定 to the HW+ decoder chooser on Galaxy S26 Ultra (SM-S948 family, API 36+). Start a video in landscape, open HW+, then choose 画質設定 and 輪郭補正を試す. To compare, choose 直接出力に戻す. Use during playback. No first frame within 3.5 seconds triggers a return to direct output.
- The filter checks local media, decoder, speed, display and thermal conditions. Supported video is progressive 8-bit H.264 with known BT.709 SDR metadata and range, square pixels, no rotation, at most 1920 × 1080 and at most 60 fps after playback speed adjustment. Scaling down, protected media, PiP, HDR, 10-bit, unknown metadata and other unsupported conditions keep direct output.
- The opt-in path connects the decoder to a SurfaceTexture, samples the external texture with linear interpolation, applies a bounded directional luminance correction and displays the result through an EGL child surface. The five-sample shader limits overshoot against local RGB extrema. This is an experimental enhancement with additional memory and GPU cost. There is no frame synthesis, AI, HDR conversion or forced change to the native decoder. Device support for switching the active output can vary.
- **QualityFit** adjusts rounding of the video rectangle and subtitle layout and invalidates outdated zoom calculations. **QualityRgb** selects RGBX8888 in place of the unset RGB565 fallback while respecting explicit preferences. This only affects paths using the RGB preference.

## Rebuild

Use JDK 21 with JAVA_HOME set, Python 3, Bash, unzip and the following three inputs in the tools directory.

| File | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | 2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce |
| r8.jar (8.13.17) | d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74 |
| android.jar (API 37.0 r2) | bf1b4387cc7ca94fc6ef684f040d9d16fbf16248e181819f020736ea2053f177 |

Run from this directory.

    bash build.sh /path/to/Hiro_Morphe_Patches_v1.0.488.mpp /path/to/tools /path/to/new.mpp 2026-12-13T09:29:36

The expected output is 49,938,998 bytes with SHA-256 2e3ebfe77df956455b688701c20c77661e35a144fd952b924ee98290f6432536. The delta was also verified against the preceding 1.0.488 release. The build checks 786 previous provider classes.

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

The twelve builds in tests.json cover the previous release, unchanged selections, default selections, all selections and all nonempty subsets of the new items. Q denotes GPU, R RGB and Z fit. Applying only the previous full selection produced byte-identical output to 1.0.488. All 19 native libraries matched in the full build.

Results include 282 simulated session checks, 124 shader draws, 38 Android framework tests and 101,304 geometry cases. Of these geometries, 37,647 showed less aspect error and none showed more. The comparison measures integer rounding. These checks do not measure playback speed, power or perceived quality. Hardware decoder switching and visual quality still require a physical Galaxy test.
