# Berry Browser 3.84.37 startup waits

Hiro v1.0.471 adds a five-second deadline to the startup continuation. In 3.84.37 the foreground task can wait on two WebView state changes or join a parallel task that needs the WebView first. No settings, site settings or ad blocker waits are skipped. The timer also limits configurations with a longer or disabled provider timeout.

The callback checks both the active wait and the activity lifecycle. It performs a conditional state update using Berry's existing state flow. For the uninitialized path it first obtains the system WebView provider through CookieManager.getInstance(). The code never reads or writes cookies. If the provider is unavailable, no success signal is sent. The callback runs on the main thread independently of the provider startup executor. It cannot recover from a blocked main thread or a missing system WebView.

On 3.84.37, the MessageQueue patch leaves the original target SDK, permissions and startup providers intact, even when selected. It avoids a full DEX rewrite. Other versions retain the previous queue behavior.

## Build

Use JDK 21, Bash, GNU coreutils, unzip, Python 3 and the files below. The two queue source files supply the bodies for the existing anonymous provider callbacks. Unchanged classes and unrelated methods are retained from the base archive.

```sh
bash build.sh Hiro_Morphe_Patches_v1.0.470.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.471.mpp 2026-12-12T15:14:02
```

Expected SHA-256 is `cc45fb0e3c8e395a34e93aee43fc9f9a9f9aae7695a2bd3079b6d4b8a2022253`.

| File in the tools directory | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | `2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce` |
| r8.jar (D8 8.13.17) | `d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74` |
| java-base.jar | `028c429a6435d5ac3e669d66fcb40097aae938c221a26bfffedf26c651efb7a8` |
| android.jar | `4566663c3876e022b4fa4ced8c8697c4ab1688267f090114fd92d027b32e619b` |

## Regression checks

- Applied the six selected patches to split packages for 3.84.37 and 3.84.27, checked the package manifests, and compared the resulting DEX definitions.
- Checked the deadline with a controlled clock, including immediate completion, changes in wait phase, destruction, and failed provider access.
- Checked normal navigation and restoration with extracted code in Robolectric. These tests use doubles for the device, WebView and other dependencies.
- The affected device's original wait state and recovery have not been confirmed.
