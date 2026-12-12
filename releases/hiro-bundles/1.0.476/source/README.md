# Berry Browser first-tab startup in Hiro v1.0.476

This release updates the foreground-tab patch on Berry Browser 3.84.37. Its original first-tab path can join a job waiting for WebView before the first access has happened. A previous recovery timer provided that access only after five seconds.

The patch now posts a callback for the next main-loop turn when the job is still waiting for the first access. Two other paths that already have an initialization in progress get a 350 ms grace period. Natural completion cancels the effect of the probe. The callback checks the wait stage, WebView state, activity lifecycle and generation, and requires successful provider access before the early state update. It uses the same CookieManager entry point as the previous fallback without reading cookie values. The original five-second deadline remains available if the early probe fails. The existing queue selection, target SDK behavior, permissions and browser settings remain unchanged.

## Build

Use JDK 21, Bash, GNU coreutils, unzip, Python 3 and the tools listed below.

    bash build.sh Hiro_Morphe_Patches_v1.0.475.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.476.mpp 2026-12-12T18:17:29

Expected SHA-256 is `1de58654a52ca1528d8f66252ad80a4ae57b15a9de9c1043f04bc63033e33671`.

| File in the tools directory | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | `2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce` |
| r8.jar (D8 8.13.17) | `d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74` |
| java-base.jar | `028c429a6435d5ac3e669d66fcb40097aae938c221a26bfffedf26c651efb7a8` |
| android.jar | `4566663c3876e022b4fa4ced8c8697c4ab1688267f090114fd92d027b32e619b` |

## Verification

- Rebuilt the split Berry 3.84.37 package with all six patches and with the queue patch turned off. Checked target SDK 37 and 36 respectively. Also rebuilt 3.84.27.
- Exercised the startup code extracted from the patched APK on a simulated API 37 environment. With a ready mock provider and no original notification, time to the added callback changed from 5000 ms to the next loop turn for uninitialized WebView, and to 350 ms in the two loading states.
- Tested normal completion, teardown, competing callbacks, failed access, retries, and preservation of tab restoration. These controlled times exclude real provider, device and page load latency.
