# Hiro 1.0.485 · MX Player Pro 1.93.4 (2001002584)

Apply to the original complete split package. Keep your usual selections and signing key. The three new selections default to on and can be deselected independently. Keep the existing tag-row, list insets and MessageQueue patches selected if already in use. There are no new permissions or SDK changes in this release.

## Scope

- On Galaxy S26 Ultra (SM-S948 family, API 36+), the display selection makes a seamless-only frame-rate request on the current HW+ output surface. The nominal video period returned by MX in nanoseconds and the current playback speed determine the hint. Pause, close and surface detachment clear the previous player’s request. The OS chooses the refresh rate. Variable frame rates and MX's fallback period of 40 ms cannot be distinguished from the reported nominal rate. This does not add frame interpolation.
- On the same devices, seek preview coalescing applies while a prior HW+ preview is still pending at the last requested position, for up to 33 ms from the seek. First requests, end of stream and other decoders retain the stock path. Swipe and long-press final seeks are unchanged. Slider release submits its latest deferred preview through the existing MX threshold when MX would otherwise omit a separate commit. No delayed work is scheduled.
- The startup selection applies to MX on all devices. During read-only enumeration the patch reuses the static enum array. HTTP cache checks run only for eligible sources. Storage thresholds and cache limits remain intact. Start and pause diagnostics query clocks only if verbose logging is enabled. Pending buffer progress updates on the player Handler are coalesced by event code. Network reads, media queue sizes, decoder selection, audio synchronization and the native decoder are unchanged.

## Rebuild

Use JDK 21 with JAVA_HOME set, Python 3, Bash, unzip and the following three inputs in the tools directory.

| File | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | 2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce |
| r8.jar (8.13.17) | d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74 |
| android.jar (API 37.0 r2) | bf1b4387cc7ca94fc6ef684f040d9d16fbf16248e181819f020736ea2053f177 |

Run from this directory.

    bash build.sh /path/to/Hiro_Morphe_Patches_v1.0.484.mpp /path/to/tools /path/to/new.mpp 2026-12-13T08:16:09
    bash tests/run.sh
    bash tests/robo/run.sh /path/to/robolectric-tools

Only the three classes built from runtime/ are embedded as separate application extensions. The compile-time contracts in stubs/ and the test fixtures are excluded. The build verifies the normalized DEX of all 776 prior provider classes, the archive and the 89 JVM catalog entries. The Android catalog retains the extra six entries from the previous release. Two builds and a reconstruction from the delta produced the same 49,776,308-byte MPP (SHA-256 f9254f8fbb6efbe0465c53e4dee2d7960b838cc148875b805dc594f61d37855f).

## Validation

- The host suite passed 288 checks. Robolectric 4.18.1 with JUnit 4.13.2 passed five tests per API on 36 and 37 using modeled MX and display endpoints.
- Morphe Desktop 2.7.0 validated and rebuilt the complete three-part APKS in 11 configurations. See tests.json for the unsigned results. F denotes the frame-rate selection, S the seek selection and O the startup selection. Baseline uses the previous release, prior uses the same selections on the new release. Those APKs matched byte for byte. Default and all also matched. Compared with baseline, the default APK kept the manifest, resources, and all 19 native libraries. Only DEX and associated baseline profiles changed. Disassembly confirmed the installed method calls.
- The two Manager parser revisions each passed 26,410 checks, with another 51,264 classifications including clones. Only MX Player Pro gains an update from 1.0.484.
- Physical device playback, actual refresh switches, elapsed times, dropped frames and battery use have not been measured. For comparisons on the device, use the same video, same player options and brightness. Compare playback with each selection toggled, including pause, rotation, next video, slider release, 1x and 1.5x speed.
