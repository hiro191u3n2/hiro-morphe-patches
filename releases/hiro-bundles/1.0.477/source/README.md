# Berry Browser first-tab startup in Hiro v1.0.477

This update changes only the WebViewDeadline timer in the foreground-tab extension, alongside the bundle manifest. The new check is used by the existing Berry Browser 3.84.37 startup hooks while WebView startup or first access is in progress. The timer does not run on ordinary link navigation.

The first check is due 80 ms after the wait starts. If that access fails, retry once at the previous 350 ms mark when it is still ahead. A delayed first attempt never replays a missed check. The original absolute five-second fallback remains in place. The uninitialized path still runs on the next main loop turn. Checks for natural completion, activity lifetime, generation and the exact waiting state remain unchanged.

## Build

Use JDK 21, Bash, GNU coreutils, unzip, Python 3 and the tools listed below.

    bash build.sh Hiro_Morphe_Patches_v1.0.476.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.477.mpp 2026-12-12T18:36:10

Expected SHA-256 is `f009f2b5234836f7304d28bad9334ad928ef0a9c3ed37652470c19d434fac4f2`.

| File in the tools directory | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | `2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce` |
| r8.jar (D8 8.13.17) | `d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74` |
| java-base.jar | `028c429a6435d5ac3e669d66fcb40097aae938c221a26bfffedf26c651efb7a8` |
| android.jar | `4566663c3876e022b4fa4ced8c8697c4ab1688267f090114fd92d027b32e619b` |

## Verification

- Rebuilt the split Berry 3.84.37 package with all six patches and with the queue patch turned off. Checked target SDK 37 and 36 respectively. Also rebuilt 3.84.27.
- Compared the startup code extracted from both patched APKs on a simulated API 37 environment. With a ready mock provider and a missing notification, both in-progress states resumed at 80 ms instead of 350 ms. The uninitialized case still resumed on the next turn. Device startup and page display times were not measured.
- Tested early and late dispatch, reentrancy, failed access, original notifications, activity destruction and competing launches. Rechecked tab restoration, ordinary navigation and the selection shown in Manager.
