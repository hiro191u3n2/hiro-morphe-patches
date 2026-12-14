# Hiro 1.0.516 · MX Player Pro 1.93.4 (2001002584)

Reapply the existing HW+の画質設定とGPU輪郭補正（S26 Ultra） patch to the original split package. Keep the signing key used for the previous installation. Other playback and toolbar selections remain independent.

## Controls

On SM-S948 devices running API 36 or later, open HW+ → 画質設定 during playback. Automatic correction is enabled by default for eligible video. フレーム補間 is an experimental feature. It starts off. Select 60 fps for the first trial or 120 fps to request a higher output rate. The app stores the choice and the independent automatic and anime switches. It stores no clip name or playback history for interpolation. Switch to オフ to keep the existing correction with no interpolation. Use 直接出力に戻す to compare against direct playback.

### Fine patterns and motion in 1.0.516

Select 最大 for the strongest detail correction. With compatible local SDR footage, enable both super-resolution options and choose a 120 fps target. Retain the original signing key and reapply the HW+ patch to the original 1.93.4 package. Existing choices remain intact. In 左右比較 the left half shows original sampling and the right half shows the correction. Switch interpolation off temporarily to compare only decoded frames.

The 強 and 最大 presets use samples from the center, sides and corners to estimate how contrast changes across an enlarged pattern. A coherent direction and support from both sides of a line or strong fine-scale gradients allow recovery of fainter detail. Closely spaced parallel lines get less repeated sharpening along the same direction. At native size and in the lighter path, the filter uses pixel phase, slope and curvature to stabilize thin lines. Contrast limits protect strong silhouettes and flat regions. The 標準 spatial setting keeps its previous processing.

The temporal stabilizer puts less weight on older samples when they cannot be aligned. On a poor match it can try two more diagonal displacements, including longer oblique steps. Color, profile and border checks limit their contribution. The full SDR motion search now uses eight candidates between existing directions when a short vector wins. It reduces the weight of ambiguous matches on repeated patterns. Candidate count and the final full-resolution blending pass stay the same. Lighter interpolation and HLG use their previous search. The 120 fps target, adaptive fallback, thermal protection and comparison controls remain available. The additional registration work may increase GPU time.

### Fine detail and motion in 1.0.515

Use 最大 with both super-resolution switches and the 120 fps target on a compatible display. 左右比較 shows the original sampling on the left and the correction on the right. To judge decoded frames alone, turn interpolation off during the comparison.

On enlarged low-resolution SDR video, 強 and 最大 use the position inside each source pixel to correct the variable blur from bilinear sampling. The nine existing luminance samples help distinguish a fine mark from a strong silhouette. The extra correction fades away as the local range approaches 0.51. The lighter path also works at native size. It estimates line strength from the slope and curvature, reinforces supported peaks and damps weak, scattered noise while leaving flat regions alone.

The real-frame stabilizer now uses the scores from the four axial matches to steer its four closer samples. At 2× enlargement these can track half-pixel horizontal and vertical motion as well as diagonal shifts. Contrast, color and shape checks still reject mismatches. The interpolation pass measures red, green and blue gradients separately using three centered 2×2 patches. At moderate effort it fits a fractional vector after testing the four-pixel search ring. The fit still reads 12 pairs of endpoints. Extra arithmetic and later search termination can cost GPU time.

This update keeps the 120 fps request, comparison controls, source eligibility, thermal limits and adaptive fallback from 1.0.514. No device measurement of frame rate, heat or playback quality is available.

### Adaptive 120 fps with 強, 最大 and 左右比較 in 1.0.514

Select 最大 and フレーム補間 → 120 fps, then tap 適用して閉じる. The saved request applies across picture presets and comparison. The target requires a compatible display mode. A saved 60 fps or オフ setting stays as selected. On a 60 Hz screen a new 120 fps request is saved for later and the message reports the current limit.

For eligible video, missed interpolation deadlines alone no longer lower the detail tier when the effective target is 120 fps. The worker reduces motion search cost first. Persistent misses bring the target down to 60 fps if that adds frames, then pause synthesis if needed. The worker releases the motion buffers when pausing in this mode so real-frame history can be rebuilt immediately. Recovery follows the interval described under Adaptive interpolation. AI and multi-frame processing still depend on the selected switches, scale, available storage, thermal status and spatial rendering load. The HUD distinguishes a display limit, thermal pressure, missed deadlines and recovery. The output rate is a target. No device throughput or temperature measurement is available.

Host simulations tested 24, 30 and 60 fps sources with 強 and 最大, both with and without 左右比較. They count generated frames, delay synthesis while real input stays on time, check the 60 fps step for 24 and 30 fps, and verify direct return from the original cadence for 60 fps. They also check five-frame history, the AI and temporal shader uniforms, recovery timing and temperature changes.

### Fine texture at full and reduced load in 1.0.513

For low-resolution local SDR video, use 強 or 最大. Tap 最大 to activate both reconstruction options. Choose 120 fps on a compatible display or 60 fps for a lower target. For a stationary comparison, turn off interpolation, enable 左右比較 and tap 適用して閉じる.

At full quality a balanced nine-point curvature estimate and a broader neighborhood guide restoration of softened marks. Extra brightness range is limited to features with support from both sides. Color and luma contribute to history registration, with bounded luma reuse around crests and stronger shape requirements elsewhere. The reduced path uses the existing samples to improve narrow lines, including at native size. It does not need additional texture reads. The lowest tier retains its previous spatial path.

The full SDR motion pass probes oblique offsets and skips distant positions on a good early fit. The moderate SDR pass can also refine a short vector once. The compositor permits a slightly wider luma difference for well matched samples of similar chroma. Extra work on difficult frames may increase GPU load and battery use. No changes to the thermal limits, eligible formats or comparison controls. GLSL comments live in the Java source to keep the compiled string below the constant pool limit.

### Texture and fine motion in 1.0.512

On eligible local 8-bit SDR material (short side at most 720, long side at most 1920, enlargement at least 1.25× along both axes), try 最大 with 複数フレーム超解像, AI超解像 and 120 fps on a compatible display. Tapping 最大 re-enables both restoration options. For a spatial comparison switch interpolation off and use 左右比較, then 適用して閉じる. The source appears on the left.

At full quality 強 and 最大 now estimate a structure tensor from the existing nine-pixel neighborhood. Dominant curvature across parallel strands can reveal faint repeating patterns. Local signal range, edge and skin guards constrain the extra response. History lookup also considers four diagonal neighbors at output resolution when the axial search leaves a color mismatch. A pair of signed slope comparisons controls the amount of luminance carried forward from the preceding real frame. The same halo and color bounds apply. The reduced spatial path remains unchanged.

At full SDR effort the interpolation search tests small diagonal offsets and a fractional match before more distant candidates. Final subpixel refinement now covers vectors up to 13 pixels. Both fits require a residual improvement above 9%. On conflicting chroma the compositor can preserve an exactly stationary overlay pixel. Extra sampling can raise GPU load. Existing load and thermal limits, HLG motion estimation, and comparison isolation remain in effect.

### Fine detail and motion in 1.0.511

For low-resolution local SDR, select 最大, 複数フレーム超解像 and AI超解像. Enable 60 or 120 fps for smoother motion when the input rate and device workload permit. To inspect individual decoded frames, turn off interpolation and enable 左右比較. The left side shows the original sampling. Tap 適用して閉じる.

The spatial filter looks for faint lines and curves by checking changes in brightness in multiple directions, including diagonals. It restricts changes near isolated noise and ringing. At full quality during multiframe reconstruction, the final brightness estimate can also use a matching sample from the last real output. A short search compares the current color and signed slopes across both coded axes. The result remains inside the same brightness and color limits used for spatial restoration. Cuts, disocclusions, inconsistent motion, unavailable history and the comparison boundary limit reuse. This can still enhance compression artifacts.

In the full-effort SDR interpolation pass, a local gradient fit can refine a motion vector up to eight pixels long. The change must reduce the matching error on the original samples by more than 9%. Independent validation samples still contribute to confidence. The added work may affect battery use or frame pacing. The lower effort modes and HLG keep their existing motion estimator.

### Comparison and motion in 1.0.509

A report of correction stopping when 左右比較 was selected led to testing the entire settings flow. In 1.0.508 the positive button during correction selected direct output, the split flag lived only in the current renderer and comparison depended on the advanced upscaling program. Without the device log the exact trigger on the phone is unknown.

On eligible local SDR video choose 左右比較, then 適用して閉じる. The left half uses the original video and the right half receives the current corrections. The preview can refresh the last image once while paused. Returning to direct output requires confirmation. During direct playback, wait for the format check, select 左右比較, then tap 左右比較を開始. Temporary surface changes on the same player and clip retain the comparison. This choice is local to that playback. The two sides use separate interpolation regions so that motion cannot bring the corrected image into the original half. Interpolated frames are estimates on both sides. Turn interpolation off to compare actual source frames only.

Both SDR programs support comparison at every load level, including native size. 強 and 最大 also adjust local detail and smooth diagonal steps at native size or above on sources up to 1080 × 1920 in either orientation. The separate AI and multiframe requirements remain unchanged. HLG, protected surfaces, power saving, thermal constraints and other existing exclusions still apply.

### Soft edges and fine lines

For the most pronounced correction select 最大. To compare, enable 左右比較. If the video develops harsh outlines or grain, try 強 or 標準. Both 強 and 最大 measure how brightness changes across a blurred boundary at several distances. A monotone profile with contrast extending beyond its central slope gets a narrower transition. A separate check identifies thin strokes flanked by opposing slopes. Confidence and local limits reduce the response to flat regions, isolated noise and abrupt block boundaries. This changes perceived edge sharpness and cannot reveal the original appearance of a missing feature.

At the intermediate processing tier the label 輪郭のみ indicates a low-cost edge pass. Temporal accumulation, the learned model and portrait emphasis stay off at this tier. The lowest processing tier keeps only inexpensive detail changes using existing samples. With an explicit 60 fps choice or a 60 Hz display limit, repeated misses in 強, 最大 or comparison can still pause synthesis first. It checks for 0.75 s of timely real frames before allowing full detail again. After six more seconds of stable rendering, it can retry interpolation. Heat and load limits apply throughout.

### Picture priority and comparison

During HW+ playback open 画質設定. For eligible low-resolution SDR enlarged by at least 1.25× along each axis, select a preset under 画質優先. The initial choice is 強. AI超解像（試験版） and 複数フレーム超解像 default to enabled. Saved switches are retained. Tapping either 強 or 最大, even if selected, enables both. You can change the two switches independently. Changes reset history. 左右比較 lasts for this session and shows the original linearly sampled image on the left and the processed output on the right. Comparison, 強 and 最大 support the same 120 fps ceiling as 標準. The app retains the previous rate preference.

| Preset | Interpolation ceiling | Maximum real frames | Learned weights |
| --- | ---: | ---: | ---: |
| 標準 | 120 fps | 2 | 208 |
| 強 | 120 fps | 5 | 1,036 |
| 最大 | 120 fps | 5 | 1,036 |

The stored interpolation request remains available when leaving a preset. Thermal or workload reductions can pause enhancement. A compile, link or uniform failure in the optional shader falls back to the base spatial program. HLG and UHD keep their previous processing. Standard uses the [previous model](tests/superai/README.md), with an extra luminance limit of 0.035. To compare with the 1.0.505 path choose 標準 and disable both reconstruction switches.

Strong and Maximum use a [new model trained on compressed and clean examples](tests/plusai/README.md) and multiscale local contrast. The clarity function limits the adjustment using signal, skin, ringing, color and neighborhood estimates. It can exaggerate texture or compression artifacts. No model reconstructs missing ground truth. The larger temporal window compares each prior against the current frame, rejects unsuitable local matches and suppresses low-motion noise. The renderer rotates GPU textures and does not feed synthetic intermediate frames back into the history. Allocation checks limit the optional five RGBA-sized frames to 96 MiB. A failed extension uses shorter history. The on-screen count is the number of available real frames. An individual pixel can reject any preceding frame.

When enabled, portrait emphasis uses Android FaceDetector on a small local copy with a longest edge of 288 pixels sampled at intervals of at least 280 ms. A GPU fence gates readback. A separate worker locates the dominant face and estimates its eye line, hair and clothing regions, where the shader adjusts local detail while protecting flat skin. No face recognition, identity generation, remote calls or disk storage of detector inputs. This heuristic may miss a face or focus on the wrong area, especially during fast movements. The face label requires a usable location. If detection fails, ordinary enhancement remains available.

### Experimental local export

Choose 動画全体をAIで高画質化して別名保存（試験版） and confirm. Keep the screen open. Export decodes the current local source independently, applies the maximum shader with up to four prior real frames and encodes a new H.264 MP4. Movies/Hiro receives a new pending MediaStore item that becomes visible after checks. Cancellation or a reported error requests deletion of this pending copy. Original video and saved preferences are preserved. Portrait emphasis during export is conditional on rotation. Export preserves the frame timestamps and copies one AAC track if present. Silent inputs are supported. Subtitles are omitted.

The input must be eligible 8-bit SDR, ≤10 minutes, ≤60 fps, even dimensions, short side 64–720 pixels, long side ≤1,536, and allow 1.25× enlargement. Output is limited by 3×, a 1,080-pixel short edge, a 1,920-pixel long edge, device codecs and free storage. A protected window, unsupported format, thermal stress or unavailable encoder may prevent saving. Android device codec, face detection accuracy, storage and thermal performance remain unverified. The host export harness tested the shaders with 12 H.264 frames and an AAC track through FFmpeg. It did not run the Android codec stack.

### Low-resolution SDR

Automatic correction includes 低画質補正 for eligible SDR clips with a short side of at most 720 pixels and a long side of at most 1920. For example, a large enough view can take 640 × 360 to 1920 × 1080, 480 × 854 to 1440 × 2562 and 1280 × 720 to 2560 × 1440. This changes the playback buffer only. The original file stays unchanged.

The starting strength depends on resolution and, when both are usable, the declared video bitrate and frame rate. The shader inspects local contrast, compression seams and fine edges. It suppresses speckles, compression halos and weak color bleed, smooths banding and oblique edges, and adjusts detail including shadows. HLG stays on its 10-bit path. The effect varies by clip and cannot recover missing detail.

When the rendering tier permits, the spatial pass uses the previous real frame even with 60 or 120 fps synthesis selected. A seek, discontinuity, transform or color change invalidates history. The lighter tier lowers the amount to 55% of the base and drops temporal reuse. The lowest tier skips this extra filter. Heat protections and playback fallback remain active.

### Live playback readout

再生中に補正状態を表示 starts enabled. Turn it off in HW+ → 画質設定 for an unobstructed picture. The switch is saved separately from interpolation, anime and automatic correction. The translucent upper-left text belongs to the playback activity. It has no focus, intercepts no touches, uses no system overlay permission and refreshes once per second during foreground HW+ playback. Pausing or turning off the overlay stops its polling and measurement. Opening the MX dialog can pause playback.

- 低画質補正 shows the applied level 強め, 標準 or 弱め on recent outputs. 軽量 indicates the reduced path. 負荷軽減中 indicates the extra filter was skipped.
- シャープネス shows the running correction tier after recent successful output. The strength varies with image content. A flat region may stay unchanged.
- 補間 reports 動作中 only after an actual successful intermediate output in the last second. 生成 counts those outputs. Waiting for valid input, disabled interpolation, a rate already close to the target, load and direct output are separate conditions. Even a generated frame may reuse original pixels when the motion estimate is unreliable.
- 入力 measures distinct source frames with a successful output. GPU measures successful EGL swaps, including synthetic frames. Both use the last second and require a sufficient time span. A stalled worker invalidates the reading. These are independent of physical refresh and decoder queue depth.
- The size line compares oriented video dimensions with the correction surface. Android fits the result to the actual display. For compatible HLG output the size line includes HLG 10bit. Direct output shows the reason when available. The reason is tied to this player and clip and contains no file name or path.

The motion target is a request. The app checks modes at the current resolution and can limit the target to 60 or disable it. The decoder speed, audio clock and system display settings stay unchanged. The on-demand GPU出力 reading measures successful EGL swaps over a rolling window of up to two seconds. 生成 counts submitted intermediate frames, including any regions that use an original pixel. 見送り counts canceled synthetic positions. These measurements cannot tell how many distinct frames the display showed.

## Picture and format coverage

- Correction keeps at least the original pixel dimensions after orientation. The low-resolution SDR path permits up to 3× enlargement and other sources retain the 2× cap. Enlargement is limited by the view and by 3120 × 1440 in landscape or 1440 × 3120 in portrait. Examples include 3840 × 2160 → 3840 × 2160, 2160 × 3840 → 2160 × 3840 and 1920 × 1080 → 2560 × 1440 when the view allows. The worker checks actual EGL dimensions, maximum texture size and viewport capabilities before switching MX surfaces. Failures leave or restore direct playback. No lower-resolution correction target is selected under load.
- The metadata probe accepts 0, 90, 180 and 270 degrees and normalizes corresponding negative angles. The displayed width and height must match the probe. A decoder that already presents a quarter turn can report those dimensions without setting the axis swap flag. The decoder keeps the coded dimensions. The shader composes a missing turn with the producer's crop and vertical flip. A transform already interchanging axes is retained for a quarter turn. A producer sign check handles 180°. Nonstandard producer transforms can still need device-specific validation.
- Spatial correction uses local luma enhancement and bounds the change near edges. The light tier reduces work. The separate anime option remains available.
- Local progressive AVC and HEVC Main with supported parameter sets, VP8 and VP9 profile 0 are eligible. The probe checks 8-bit 4:2:0, dimensions up to 3840 by 2160 in either orientation, supported rotation, no conflicting declared aspect or crop, and a single unprotected video stream. VP playback requires a matching clear sync frame header up to 4 MiB. The actual MX decoder codec and layout are checked again. The opaque MediaCodec output ID is accepted only after these checks.
- BT.601 and BT.709 are supported. Missing color tags alone no longer disqualify an otherwise compatible signal. Explicitly contradictory or unsupported color metadata stays excluded. Unspecified tags are imperfect evidence. The render worker checks the Android dataspace on each frame and falls back on incompatible output. HDR outside the Main10 HLG path below, protected content, network streams, PiP and power saving retain direct playback.
- The URI probe recognizes ordinary local paths, local MediaStore video and file items, and selected individual Android media and external-storage documents. It uses existing read access and requires a bounded regular file. Cloud services, arbitrary providers and ambiguous streams remain outside the filter.
- The view may be up to six times smaller on either axis. The corrected image is scaled only for final composition. Small windows and 4K sources can use more GPU time and memory than in previous versions. The two 3840 × 2160 RGBA8 or RGB10_A2 motion surfaces alone occupy about 63.3 MiB, excluding the motion field, decoder and swap chain.

### AVC compatibility

The AVC probe recognizes raw parameter sets, Annex B, separate and combined SPS and PPS buffers, 1-, 2- and 4-byte NAL lengths, and AVCDecoderConfigurationRecord (avcC). Identical copies can coexist. Inconsistent parameter sets, contradictory profile, color, size and unsupported bit depth remain excluded. A missing color tag can be meaningful on a local 1280 × 720 recording. The worker continues to validate the decoded color space on each frame.

For a missing sequence header, an avc3 tag or ambiguous frame structure, the independent extractor can read one clear sync sample of at most 4 MiB. This check is off the render and UI threads. An in-band fallback requires matching sequence and picture headers and an IDR slice. For field-capable streams the probe checks frame coding and crop units and rejects adaptive field coding, explicit interlace indications and sampled field pictures. One keyframe cannot establish the scan mode of every later picture in a mixed stream. Explicitly unsupported or unreadable streams retain direct output and a more specific reason.

### Portrait layout and HLG

A valid change in surface size updates the scale on the existing child layer. The application retains the full correction buffer, the decoder connection and the interpolation history. A transient startup layout can settle during four retries without reading the entire header again. After a real rebind the automatic session allows up to three new attempts. Each rechecks ownership, media information, eligibility and power limits. Direct playback selected by the user is respected.

The experimental HDR path is limited to local, progressive, 4:2:0 HEVC Main10 with matching 10-bit luma and chroma, BT.2020 non-constant luminance, HLG and limited range. The parser verifies the bitstream color triplet 9/18/9, profile, dimensions, range and container agreement. A single printable x265 settings record is accepted under its specific UUID. PQ, Dolby Vision, inconsistent or additional HDR metadata and unrecognized parameter sets are excluded.

The current display mode must support HLG. Before redirecting the decoder, the worker requires the HLG colorspace extension, an exact packed RGB10_A2 EGL configuration, the requested HLG surface tag and actual 10-bit RGB channels. Every input must carry a BT.2020 HLG dataspace. An incompatible input restores direct output. The sharpening and motion passes operate on the HLG signal in BT.2020 with no intentional transfer conversion. The requested 60 or 120 fps still depends on input cadence, scheduling, thermal limits and GPU capacity.

## Thermal response

The readout shows the system thermal restriction separately from missed deadlines, GPU errors and power saving. It is a status level, not a thermometer. A 120 fps target on a compatible screen follows this policy when timing allows.

| 温度制限 | 24, 25 and 30 fps input | 59.94 and 60 fps input | Motion search |
| --- | --- | --- | --- |
| なし | 120 | 120 | Adaptive |
| 軽度 | 120 | 120 | Light or minimum |
| 中程度 | 60 | 120 | Minimum |
| 高温 | Direct playback | Direct playback | Suspended |

The moderate cap is 60 only when that adds frames (60 > 1.02 × input fps). The app never raises an explicit 60 fps choice to 120. A light or moderate transition no longer discards the input cadence estimate. The next source boundary applies the new policy. Existing overload and display limits remain independent.

A main-thread PowerManager listener reads the latest status to avoid stale events. A five-second watchdog covers missed callbacks and power saving. Foreground automatic mode can retry from direct output after a thermal interruption. Pause, stop, manual direct output and changing videos cancel the corresponding observer. Reopening the output still depends on eligibility, the current surface and playback state.

## Adaptive interpolation

During the first three seconds of active interpolation, ordinary missed deadlines can lighten motion analysis while keeping the requested rate. Thermal limits and severe sustained submission delays remain effective immediately. The readout shows 開始調整中 and the current search setting (標準, 軽量 or 最軽量). 処理遅延 indicates missed timing, 描画負荷 indicates spatial workload and 高温 indicates a severe thermal limit. A confirmed out-of-memory condition on the optional motion path shows メモリ不足. Other motion rendering failures show GPUエラー.

If misses persist at the lowest search cost, the renderer tries 60 Hz when that would add frames, then suspends synthesis. After about 2.5 seconds of stable processing per step it can resume at low cost and improve the rate before restoring search detail. A 59.94 or 60 fps source returns directly to the 120 Hz target. The timer restarts on further pressure. Outside adaptive picture priority, during a short timing interruption the two GPU images can be reused for up to four seconds of continued playback. The old frame pair is invalidated. Explicit disable, higher thermal pressure, spatial overload at the lowest tier, rendering failure and teardown free the storage.

## Timing and tradeoffs

- Interpolation takes roughly 10 through 120 fps after speed adjustment and requires a target more than 2% above the input. A 60 fps clip needs the 120 fps target. At 90 to 120 the normal sequence is one, one, two output positions per pair. At 10 to 120 it can request up to 12 including the real endpoint. With a missing interval, wait for eight regular source intervals to estimate playback cadence. When MX reports exactly 25 fps, two stable windows substantially at odds with the nominal rate can override it. Inconsistent, non-increasing or missing frame times can prevent synthesis. Irregular presentation timestamps are checked against observed timing.
- The renderer needs both source images. Video may lag audio by roughly one source interval plus device and presentation delays. Fast pans, complex patterns, overlays and occlusions can cause artifacts or little improvement. Select off if motion or sync looks worse. GPU workload, heat, memory and power use can rise significantly, especially with large output surfaces.
- On unstable timing, seek, crop, color, speed or setting changes the worker drops pending interpolation and reseeds from actual frames. Repeated missed deadlines and thermal stress lower or disable interpolation. The worker can retry after sustained recovery. Setup or rendering failures in the optional passes disable them for that session. The ordinary correction path has its own load and direct-playback fallback.
- Two reusable RGBA8 (SDR) or RGB10_A2 (HLG) render targets hold the spatially corrected images. A third stores a sparse motion field and confidence. Output areas above 2560 × 1440 use 16, 24 or 32 pixel tiles. Other sizes use 8, 12 or 16. A clamped active region in one reusable grid varies the analysis cost. The two source surfaces and final synthesis stay at full correction resolution. Candidate search is bounded at 15 pixels per axis at output resolution. The final shader warps the two images and rejects unreliable correspondences in favor of the temporally closer source. An output from this step never becomes the next source. During interpolation, eligible low-resolution SDR can read the previous real frame from the other render target for temporal noise reduction. It leaves the separate history texture unallocated. The standalone denoiser still runs outside interpolation. The existing spatial correction and anime option remain available.
- No Galaxy S26 Ultra hardware playback, battery, sustained frame rate, temperature or end-to-end audio synchronization measurement was available. Host tests establish control behavior and pixel results on specific fixtures.

## Rebuild

Use JDK 21 with JAVA_HOME set, Python 3, Bash, unzip and the following three inputs in the tools directory.

| File | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | 2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce |
| r8.jar (8.13.17) | d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74 |
| android.jar (API 37.0 r2) | bf1b4387cc7ca94fc6ef684f040d9d16fbf16248e181819f020736ea2053f177 |

Run from this directory.

    bash build.sh /path/to/Hiro_Morphe_Patches_v1.0.515.mpp /path/to/tools /path/to/new.mpp 2026-12-14T10:15:49

The expected output is 50,275,890 bytes with SHA-256 ff66ebbc1c17b11ed8de98c458e52aa5b84dd7fc7289402a1327a53e0b7a496f. The two release builds and the delta reconstruction matched. The build verified 799 unchanged provider classes.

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
    python3 tests/shader/restore.py --reference /path/to/1.0.504/source/quality/QualityShader.java
    python3 tests/superai/verify.py
    python3 tests/multisr/projection.py
    python3 tests/shader/super.py --reference /path/to/1.0.505/source/quality/QualityShader.java
    python3 tests/shader/check_motion.py quality/QualityMotionShader.java
    FULL_UHD=1 bash tests/motionextra/run.sh
    bash tests/hudextra/run.sh /path/to/robolectric-tools
    bash tests/meterextra/run.sh
    python3 tests/shader/orientation.py

All 13 application profiles in tests.json passed, including the previous and current default and full selections, plus every nonempty combination of GPU correction, RGB and fit. The other ten options without the modified patch produced identical APK bytes across releases. All 19 native libraries matched for equivalent selections.

The timing model passed 8,348,042 assertions, including 402,019 baseline source intervals and 1,012,994 planned outputs. The host suite covers 2,056 session checks, 48 settings and entry tests, 8 export tests, 66 format eligibility tests, 20 overlay tests, 60,855 meter checks and 27,000 load-controller checks. The GL lifecycle suite includes observed cadence, portrait geometry, thermal changes, recovery, pause, cancellation, color changes and resource failures. No playback benchmark was run on a Galaxy device.

### Tests of the three picture modes

    python3 tests/plusai/verify.py
    python3 tests/shader/plus.py
    python3 tests/shader/texture.py /path/to/1.0.509/source/quality/QualityShader.java
    python3 tests/shader/strokes.py /path/to/1.0.509/source/quality/QualityShader.java
    python3 tests/shader/fine_motion.py /path/to/1.0.509/source/quality/QualityMotionShader.java
    python3 tests/shader/fine_motion.py
    python3 tests/shader/deblur.py /path/to/1.0.507/source/quality/QualityShader.java
    bash tests/export/run.sh /path/to/robolectric-tools

### Measurements against 1.0.515

These software GLES measurements use synthetic patterns and H.264 crops. They do not predict an overall percentage improvement in video quality. Real device throughput, temperature, playback and battery use on the Galaxy S26 Ultra remain unmeasured. From this source directory run the following commands, supplying paths to both prior versions.

    base=/path/to/1.0.514/source/quality/QualityShader.java
    old=/path/to/1.0.515/source/quality
    for test in kana strands lite_strands texture_sweep
    do
        python3 tests/shader/$test.py "$old/QualityShader.java"
    done
    python3 tests/shader/small_type.py "$base"
    python3 tests/shader/pan_stability.py "$base"
    python3 tests/shader/reversal.py "$base" quality/QualityShader.java "$old/QualityShader.java"
    for test in fine_motion weave_motion fast_weave diagonal_motion
    do
        python3 tests/shader/$test.py "$old/QualityMotionShader.java"
        python3 tests/shader/$test.py
    done

| Mesa GLES test, lower RMS error is better | 1.0.515 | 1.0.516 |
| --- | ---: | ---: |
| Japanese type at 2× 最大, blur 0.78 | 11.5831 | 11.5463 |
| 36 oriented patterns at 2× 最大 | 7.592 | 5.295 |
| 36 oriented patterns at 3× 最大 | 6.931 | 5.383 |
| Reduced path, native size 最大 | 7.4615 | 6.7301 |
| Fractional movement, full search | 5.8507 | 5.3452 |
| Fast weave, 6.25–11.75 pixels | 24.1913 | 22.6336 |
| Separate 31-translation fast sweep | 33.5641 | 31.6736 |
| Diagonal motion, full search | 5.3146 | 5.0968 |
| Diagonal motion, moderate search | 9.7135 | 9.7135 |
| Diagonal motion, minimum search | 14.0851 | 14.0851 |

At 2× 最大 the extra sweep of 12 contrast and blur settings improved in 10 cases. The mean relative error fell by 7.63%, with a worst increase of 0.33%. Across twelve Japanese type checks, RMS error fell 0.26–0.56%. This fixture measures similarity to a reference image. It does not measure reading accuracy.

On the 2× AVC tests at 最大, mean registered luma variation decreased by 0.12% during reversals at full quality and 0.89% on the lighter path. For half-pixel pans it decreased by 0.15% horizontally, 0.54% vertically and 2.05–2.48% diagonally. Some clips still exhibit more variation. The full-quality reversal and pan tests showed a 1.6–2.4% increase in the mean 95th percentile of the absolute differences. Interpolation improved the test averages, but fast motion and occlusions can still cause visible errors.

### Historical measurements of 1.0.515 against 1.0.514

From the current source directory run the following comparisons. The Japanese fixture requires Noto Sans CJK JP and fontconfig.

    old=/path/to/1.0.514/source/quality
    for test in kana small_type strands lite_strands pan_stability
    do
        python3 tests/shader/$test.py "$old/QualityShader.java"
    done
    python3 tests/shader/reversal.py "$old/QualityShader.java" quality/QualityShader.java
    for test in diagonal_motion weave_motion fine_motion
    do
        python3 tests/shader/$test.py "$old/QualityMotionShader.java"
        python3 tests/shader/$test.py
    done

| Mesa GLES fixture, lower RMS error is better | 1.0.514 | 1.0.515 |
| --- | ---: | ---: |
| Japanese glyphs, 2× 最大, blur 0.78 | 11.7969 | 11.5831 |
| Oriented patterns at 2× 最大 | 7.752 | 7.592 |
| Oriented patterns at 3× 最大 | 7.130 | 6.931 |
| Reduced path, native size 最大 | 8.5675 | 7.4615 |
| Diagonal pattern, full motion search | 5.3477 | 5.3146 |
| Diagonal pattern, moderate motion search | 11.2087 | 9.7135 |
| Diagonal pattern, minimum motion search | 14.0851 | 14.0851 |
| Moving threads, 0.45–5.75 pixels | 5.4325 | 5.2285 |
| Moving threads, 6.25–11.75 pixels | 24.7160 | 24.1913 |

Across twelve Japanese text comparisons, image RMS error fell 1.30–3.20%. This is an image fidelity test. It does not measure reading accuracy. High-contrast slant position RMS was unchanged at 2× and 3×.

For 2× 最大 and four AVC samples per direction, average registered luma variation fell 8.00% horizontally and 8.56% vertically during half-pixel pans. The two diagonal directions rose by 0.61% and 0.81%. On the four reversal clips, detail correlation increased, while registered variation rose by 1.40–2.02%. For one-pixel horizontal pans, variation fell 4.61–7.34% on the full path and rose 0.33–1.47% on the reduced path. These observations apply to the fixtures only.

### Historical measurements of 1.0.513 against 1.0.512

Run from this directory with the path to the previous source release. For the motion scripts, run each a second time without the argument for the updated measurements. The text chart uses DejaVu Sans, Pillow and SciPy.

    old=/path/to/1.0.512/source/quality
    python3 tests/shader/small_type.py "$old/QualityShader.java"
    python3 tests/shader/strands.py "$old/QualityShader.java"
    python3 tests/shader/lite_strands.py "$old/QualityShader.java"
    python3 tests/shader/pan_stability.py "$old/QualityShader.java"
    python3 tests/shader/reversal.py "$old/QualityShader.java" quality/QualityShader.java
    python3 tests/shader/fine_motion.py "$old/QualityMotionShader.java"
    python3 tests/shader/weave_motion.py "$old/QualityMotionShader.java"
    python3 tests/shader/diagonal_motion.py "$old/QualityMotionShader.java"

| Software GLES chart | 1.0.512 | 1.0.513 |
| --- | ---: | ---: |
| RMS error on 36 fine patterns at 2×, 最大 | 8.687 | 7.752 |
| RMS error on 36 fine patterns at 3×, 最大 | 7.986 | 7.130 |
| RMS error on the reduced path at 1×, 最大 | 9.957 | 8.568 |
| RMS error on the reduced path at 2×, 最大 | 11.910 | 11.378 |
| RMS error on the reduced path at 3×, 最大 | 11.534 | 10.833 |
| Mean RMS on 144 intermediate frames | 7.315 | 5.970 |
| Oblique motion, full effort | 7.247 | 5.348 |
| Oblique motion, moderate effort | 12.659 | 11.209 |

On four H.264 pans, average registered absolute luma variation fell 4.77–8.36% at full quality. In four separate reversal tests it changed by −0.15% to +1.03%, with the 95th percentile dropping 2.21–3.59%. Under reduced load the worst reversal increase was 2.89%. The reduced spatial path now has its own fidelity and stability tests. The old unchanged-path assertion still applies to the archived 1.0.512 comparison. Small text RMS error fell 1.79–3.10% at 最大 across three blur settings and two scales. Some motion errors rose slightly, including a 720p pan from 0 to 0.051 code. These fixture results cannot establish subjective quality, power consumption or playback speed on a phone.

### Earlier measurements of 1.0.512 against 1.0.511

Run the following historical comparisons in the archived 1.0.512 source.

    python3 tests/shader/strands.py /path/to/1.0.511/source/quality/QualityShader.java
    python3 tests/shader/pan_stability.py /path/to/1.0.511/source/quality/QualityShader.java
    python3 tests/shader/reversal.py /path/to/1.0.511/source/quality/QualityShader.java quality/QualityShader.java
    python3 tests/shader/fine_motion.py /path/to/1.0.511/source/quality/QualityMotionShader.java
    python3 tests/shader/fine_motion.py
    python3 tests/shader/weave_motion.py /path/to/1.0.511/source/quality/QualityMotionShader.java
    python3 tests/shader/weave_motion.py

Tests use software GLES on Mesa. The photo sequences also use scikit-learn example images, SciPy, Pillow and FFmpeg with libx264. The numbers measure specific inputs and do not establish device frame rate or subjective improvement. The previous shader argument to each motion script selects the baseline for that run.

| Test | 1.0.511 | 1.0.512 |
| --- | ---: | ---: |
| RMS error against 36 known strand patterns, 最大 2× | 10.028 | 8.687 |
| RMS error against 36 known strand patterns, 最大 3× | 9.448 | 7.986 |
| Mean peak contrast, 24 faint curved strokes, 最大 2× | 34.54 | 38.45 |
| Mean peak contrast, 24 faint curved strokes, 最大 3× | 38.80 | 42.88 |
| Mean RMS error, 144 synthesized frames | 11.099 | 7.315 |
| Mean RMS error, short textile translations | 14.107 | 11.123 |
| Mean RMS error, longer textile translations | 27.673 | 26.539 |

In four 2× maximum H.264 pans, registered mean absolute luma variation fell 3.8–7.0% at full quality. At reduced quality the measurements matched 1.0.511. On four reversal and stop sequences, mean variation changed by −1.23% to +0.07%, while the 95th percentile increased by up to 2.81%. Band-limited similarity to the clean photo improved slightly. Some fast pans still have worse interpolation error. Exact scene detail lost during compression cannot be recovered reliably.

### Earlier measurements for 1.0.511

Version 1.0.510 retained the 1.0.509 MX Player Pro code. The full MX patch set generated an identical unsigned APK. The comparison below uses 1.0.509 as the source reference. The tests run the GLSL on Mesa and do not measure a handset.

| Test | Previous | 1.0.511 |
| --- | ---: | ---: |
| Peak contrast of faint curved strokes at 2×, 最大 | 29.12 | 34.54 |
| Peak contrast of faint curved strokes at 3×, 最大 | 32.57 | 38.80 |
| RMS position error of synthetic diagonal edges at 2×, source pixels | 0.0753 | 0.0406 |
| RMS position error of synthetic diagonal edges at 3×, source pixels | 0.0614 | 0.0453 |
| Mean RMS error of 144 interpolated test frames, 8-bit codes | 12.98 | 11.10 |

The stroke chart varies phase, width and contrast across 24 traces. The interpolation test uses 48 pairs and three intermediate times. In the four full-quality H.264 panning tests at 2× with 最大, mean absolute luma variation after registering the frames fell by 7.1–13.7%, while adjacent contrast increased by 1.3–3.7%. In the reduced tier, which has no temporal pass, variation increased by 1.3–3.0%. These results are specific to the two example photographs at two compression levels. They cannot establish an increase in actual resolution.

In 1.0.509, 90 split cases compare the left and right sides to their respective reference renders across five scales, three processing tiers, three presets and two SDR shader variants. Android API 36 and 37 host tests include starting comparison from direct output, closing the settings without leaving correction, cancelling the direct-output confirmation and explicitly returning to direct output. The session tests also cover a paused redraw request and an MX surface rebind.

Against 1.0.508, the Mesa diagonal edge test reduced RMS edge-position error by 16.7% at 2× and 15.9% at 3×. On two panning photo crops blurred, reduced and compressed with H.264 at CRF 27 and 34, adjacent luminance differences in 最大 at 2× increased 5.9–8.6% at full processing. Registered mean absolute frame variation also increased by about 0.05–0.11 codes out of 255. This can emphasize noise and does not demonstrate a reduction in flicker. No Galaxy handset performance or image quality measurement is implied.

The 1.0.508 Mesa test renders 72 synthetic edges per magnification, with three contrasts, three blur widths, two slopes and four subpixel positions. The mean 10–90% transition width is in source-pixel units. Smaller values indicate a steeper edge. These measurements use the same shader settings on a single frame with no prior history.

| Mode | Scale | 1.0.507 | 1.0.508 |
| --- | ---: | ---: | ---: |
| 強 | 2× | 4.021 | 2.755 |
| 強 | 3× | 3.981 | 2.694 |
| 最大 | 2× | 3.622 | 1.769 |
| 最大 | 3× | 3.580 | 1.709 |

The thin-stroke test for 最大 at 3× measured a reduction in mean full width at half maximum from 2.749 to 2.164 source pixels. The tested low-amplitude noise and compression fields retained the same flat-region values. These measurements do not predict a percentage gain in actual resolution or visual quality on a device.

For 1.0.507, a comparison against 1.0.506 matched all 128 standard-mode RGBA8 test frames. The Mesa tests include the comparison boundary, color bounds, face masks, individual history slots, scene changes and reduced load. The [compressed clip fixture](tests/plusai/README.md) quantifies visibility separately from fidelity. The lifecycle tests exercise priority changes, history resets and optional allocation failures.

### Standard mode super-resolution tests

For each of 24 synthetic clips, compare reconstructed output with the original high-resolution reference after an area-averaged reduction. Strokes, textured regions and frequency sweeps move at fractional source-pixel steps. At 2× and 3× on Mesa the mean of per-clip RMS errors in 8-bit units was as follows.

| Reconstruction | Mean clip RMS |
| --- | ---: |
| Existing 1.0.505 correction | 7.3096 |
| Multi-frame | 7.1438 |
| AI | 6.1926 |
| Combined | 6.1905 |

Every enabled mode improved over the baseline in this set. The combined gain over AI alone was small and some individual clips favored AI alone. A 30-frame static test with AI showed up to one code difference between the final two frames. Fast edge, uncovered background, cuts, history reset, rotated and mirrored inputs and scales from 1.125× through 3× are covered. Tests also checked the 1.25× boundary, fallback on compile, link and uniform failure, and disabled output against 1.0.505. These synthetic measurements do not establish perceptual quality, actual phone speed or power consumption.

### Low-resolution checks

On Mesa, a synthetic 128 × 72 SDR chart at 3× enlargement and full strength gave flat-patch standard deviation 2.244 → 1.832 and a boundary step 3.761 → 2.287 in 8-bit code units. The diagonal RMS error on the 45° fixture was 2.325 → 1.819. In a separate static-scene sequence with restoration active, reusing the previous frame reduced the RMS frame difference from 1.828 to 1.221. The moving edge and cut checks passed.

The single-frame AVC round trips use FFmpeg with libx264. At CRF 24 the 360p flat-patch deviation changed from 2.614 to 2.581. At CRF 30 the 360p, portrait 480p and 720p examples had little or no measured change in that patch. These fixture-specific numbers do not estimate perceived quality on a phone. The disabled path matched the 1.0.504 reference across three scales and three tiers. Playback tests requested both interpolation goals, checked the previous attachment, and verified fresh history after seeking.

### 720p compatibility verification

The API 36 and 37 tests use synthetic 1280 × 720 AVC sequences with unspecified color. They cover separate, repeated, padded, packed and in-band headers, a frame-coded sequence with a field-capable SPS, actual field flags and malformed length prefixes. Additional cases check a 318-byte slice whose four-byte length looks like an Annex B prefix, plus a header probe ending at an emulation-prevention byte. The dialog test checks that the eligible clip enables 今回だけ補正 while the PQ variant remains excluded. The fixtures are independent of any actual phone recording.

### Rotation and native dimensions

Eight external-texture draws on Mesa exercised both UHD orientations and all four rotations using the actual transformation matrices from Java. The maximum difference on the asymmetric grayscale chart was one code value out of 255. Host tests check already turned buffers, crop, direct fallback on size or hardware limits, the 30 to 120 fps readout, timestamps, stale events and off/paused behavior. These checks cannot establish real phone performance, especially for 4K with interpolation.

### HLG verification

The metadata tests include native 2160 × 3840 and rotated 3840 × 2160 HEVC headers, incompatible profiles, spoofed tags, malformed encoder records and unsupported or protected inputs. Session tests cover a changing surface, rebind, loss of display support and fallback. Simulated EGL failures exercise missing extensions, incompatible configurations and channel depth. On Mesa, RGB10_A2 test ramps retained all 1,024 code levels per channel through the spatial and motion tests. Both UHD orientations exercised three motion search densities. The tests supply controlled external RGB textures. They cannot establish the precision of a phone decoder's YUV conversion or actual HDR display output.

### Edge fixtures

The correction shaders completed 810 test draws on Mesa. The following earlier shader comparison includes the reduction path for regression coverage. Current playback uses native or larger correction targets. Each value below averages the maximum adjacent luma step over 16 positions of a soft edge in an 8-bit grayscale test image. Higher values mean a steeper edge on this fixture. The increase cannot be taken as a percentage change in overall picture quality.

| Output scale | 1.0.492 | 1.0.493 |
| --- | ---: | ---: |
| Native | 56.750 | 59.875 |
| 4/3 enlargement | 45.250 | 47.938 |
| 2x enlargement | 30.812 | 31.375 |
| 2/3 reduction | 72.000 | 79.323 |
| 1/2 reduction | 81.375 | 87.812 |
| 1/3 reduction | 109.490 | 112.615 |

The 2/3 test models the scale of UHD to 1440p. A separate 3840 × 2160 stripe fixture at 2560 × 1440 retained the same 13.627 alias RMS. One already sharp sinusoidal pattern at 2x had slightly higher error, 8.145 versus 8.126. Sharpening can still accentuate compression artifacts, fine patterns or grain.

### Interpolation fixtures

The motion test ran 62 vector-field draws and 199 output draws. The table gives RGB root mean square error in 8-bit code units against known midpoints. The two pan tests exclude a 16-pixel border. These fixtures include a displacement outside the motion search to show its limit.

| Synthetic motion | Repeat nearest | Linear blend | Motion |
| --- | ---: | ---: | ---: |
| 1280 × 720 pan by 6 px | 30.444 | 15.450 | 0.000 |
| 1920 × 1080 pan by 8 px | 39.036 | 24.746 | 0.000 |
| Detailed texture shifted by (10, 4) | 59.691 | 51.703 | 40.584 |
| Detailed texture shifted by (0, 16) | 59.693 | 51.649 | 59.658 |

For the last case 99.90% of pixels match the nearest source. The separate Java GL integration test used real external textures on Mesa. It checked endpoint equality, midpoint error, texture reuse, reset, deliberate framebuffer failure, spatial fallback, state restoration and release.


For the SDR tests at 3840 × 2160 the vector grids measured 240 × 135, 160 × 90 and 120 × 68. The vertical tests transposed these dimensions. Across those six cases the original endpoints matched the full-resolution spatial result byte for byte. On a controlled 4-pixel translation, midpoint RMS error was 0.0276 to 0.0280 compared with about 20.757 for the nearest source. Fewer search sites alone do not predict device throughput. Fast motion and small objects can be less accurate at lower search density.
