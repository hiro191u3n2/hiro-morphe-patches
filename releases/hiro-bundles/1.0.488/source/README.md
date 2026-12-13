# Hiro 1.0.488 · MX Player Pro 1.93.4 (2001002584)

Use the original full split package with your existing signing key. The six MX selections below work independently. The existing tag and MessageQueue selections remain unchanged. No permissions or SDK changes were added.

## Playback and layout

- **DisplayRate** on Galaxy S26 Ultra (SM-S948 family, API 36+) makes a seamless request on the active HW+ output surface after native start and when the surface changes. It checks preparation, video size and speed events, avoids repeating identical hints, and clears them on pause, detach, close or error. MX supplies a nominal period. Its 40 ms fallback can also mean true 25 fps. Android chooses the display refresh rate.
- **Seek** on the same devices keeps only the latest pending preview while an HW+ seek is outstanding. Completion can submit that preview. A new input after a missing callback can proceed after 250 ms. A missed slider release, including a change of 500 ms or less, takes MX's normal commit route. Fast seek preferences still affect the landing position. Cancellation, pause, new content and end of gesture clear pending state. No polling thread or timer is added.
- **OpenVideo** skips diagnostic clock queries for secondary and external playback unless verbose logging is enabled. A per-scan map caches recognized MIME IDs during initialization only. All component capability checks, MX's decoder choice and network buffer limits remain intact.
- **Overlay** skips routine subtitle clock adjustment when the track list is empty. A visible seek label can be reused when its displayed second, delta, marker, view state and locale match. Forced subtitle changes and final seek handling stay with MX.
- **PerfInfo** is off by default. Both playback Properties layouts can show a snapshot of decoder mode, MX nominal fps, speed-adjusted fps, Android display Hz and seek statistics. Overlapping requests are marked unmeasured. The snapshot has no per-frame callback, file identifiers or persistent data. It provides no rendered fps or dropped-frame count.
- **TopBar** uses the existing title correction selection. It reduces the normal toolbar from 56 to 48 dp, allowing extra height for larger text. Title and action artwork move up inside the hit targets. A small centered cutout can occupy the gap between the title and actions when the status bar is hidden. Visible bars or a collision keep safe spacing.

The native decoder, VSync, presentation timestamp scheduling, frame interpolation and picture processing were left intact. There is no override of operating rate, thread priority, VFR frame timestamps, memory buffer sizes or decoder resets.

## Rebuild

Use JDK 21 with JAVA_HOME set, Python 3, Bash, unzip and the following three inputs in the tools directory.

| File | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | 2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce |
| r8.jar (8.13.17) | d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74 |
| android.jar (API 37.0 r2) | bf1b4387cc7ca94fc6ef684f040d9d16fbf16248e181819f020736ea2053f177 |

Run from this directory.

    bash build.sh /path/to/Hiro_Morphe_Patches_v1.0.487.mpp /path/to/tools /path/to/new.mpp 2026-12-13T09:08:57
    bash tests/run.sh
    bash tests/codec-test.sh
    bash tests/frameextra/run.sh
    bash tests/seekextra/run.sh
    for suite in robo overlayextra perfextra; do bash tests/$suite/run.sh /path/to/robolectric-tools; done
    bash top/tests/run.sh /path/to/merged-mx.apk /path/to/robolectric-tools

## Validation

Two builds and reconstruction from the delta produced the same 49,838,622-byte MPP (SHA-256 71e08a67776cb2891d76744aa1f905d16a48a84c7552d45d32ba5884a6ad4c94). Normalized DEX was checked for 778 prior unchanged provider classes. The catalog contains 93 JVM entries and 99 Android entries.

Morphe Desktop 2.7.0 rebuilt the complete 1.93.4 package. See tests.json for unsigned results. F is the frame-rate selection, S seek, O startup, T toolbar, U subtitle and time display, D diagnostics. Baseline uses the previous release. Prior uses the same selections on this release, explicit selects the new defaults by name, and all includes diagnostics. Rebuilt packages preserved all 19 native libraries. The default and explicit selections produced byte-identical APKs.

Robolectric tests use modeled Android 36 and 37 and stub player state. Layout checks use the MX toolbar resource and icons with a platform Toolbar substitute. Physical handset performance, playback, display switching and final appearance have not been measured.
