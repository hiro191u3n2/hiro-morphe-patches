# Berry Browser MessageQueue for Hiro v1.0.474

For Berry Browser 3.84.37 the selected patch raises targetSdkVersion from 36 to 37 so Android 17 uses the system lock-free MessageQueue by default. This also opts into other API 37 behavior changes. The patch adds no local network permission or startup provider on this version. LAN devices may become unreachable. To revert, deselect the queue patch and rebuild from the original APK.

The BFCache repair no longer depends on the queue patch, so the two can be selected independently. The other three prerequisites are retained. This change to selection applies to every supported Berry version. Earlier versions retain their previous queue logic when selected.

The Android and desktop patch providers have matching dependencies and descriptions. All runtime extensions including the v1.0.473 WebView startup recovery are retained without modification.

## Build

Use JDK 21, Bash, GNU coreutils, unzip, Python 3 and the tools below. The shim directory provides the original ABI for compilation only. The build verifies the base SHA-256 and the unchanged provider classes.

    bash build.sh Hiro_Morphe_Patches_v1.0.473.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.474.mpp 2026-12-12T17:39:48

Expected SHA-256 is `c521a1198c0e039dcf5566b0d5e159edf1150e30e0c9ab553850e780678a6f44`.

| File in the tools directory | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | `2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce` |
| r8.jar (D8 8.13.17) | `d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74` |
| java-base.jar | `028c429a6435d5ac3e669d66fcb40097aae938c221a26bfffedf26c651efb7a8` |
| android.jar | `4566663c3876e022b4fa4ced8c8697c4ab1688267f090114fd92d027b32e619b` |

## Verification

- Rebuilt 3.84.37 with all six selected, the other five only, the queue alone and BFCache alone. Verified target SDK 37, 36, 37 and 36 respectively, with min SDK 32.
- Compared the six-patch build with v1.0.473. The decoded manifest changed only in its target SDK. DEX contents matched after normalizing file order. No new permission or provider was introduced.
- Rebuilt 3.84.27 with all patches. Its manifest and class definitions matched the prior version.
- Checked startup waits and tab restoration with extracted code and simulated Android 17 dependencies. Device behavior and performance remain unverified.
