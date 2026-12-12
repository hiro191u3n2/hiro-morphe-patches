# Berry Browser 3.84.37 startup and session restoration

Hiro v1.0.470 removes the startup queue dump, preserves the Android 17 target and the existing LAN permission request, and isolates optional BFCache registration errors. The tab scheduler preserves pending GETs across both save paths and avoids delaying a visible WebView. The local start page is used only after a failed disk restore without any recoverable address or live navigation. The Instagram link provider now declares API 32 for version 3.84.37. Its runtime is unchanged.

## Build

Use JDK 21, Bash, GNU coreutils, unzip, Python 3 and the files below. The two shims are compile-only constructor declarations for the provider ABI. They are excluded from the bundle. Run the following from this directory.

```sh
bash build.sh Hiro_Morphe_Patches_v1.0.469.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.470.mpp 2026-12-12T14:48:28
```

Expected SHA-256 is `a9e469919f6c93ee89e31f7444ce206a7e7ee11055cfe2030adbc96b30c02a4d`.

| File in the tools directory | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | `2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce` |
| r8.jar (D8 8.13.17) | `d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74` |
| java-base.jar | `028c429a6435d5ac3e669d66fcb40097aae938c221a26bfffedf26c651efb7a8` |
| android.jar | `4566663c3876e022b4fa4ced8c8697c4ab1688267f090114fd92d027b32e619b` |

## Regression checks

- Applied all six selected patches to the 3.84.37 split package and rebuilt the unsigned output.
- Compared the startup behavior of code extracted from the patched APK with the previous version in Robolectric. With an intentionally blocking object queued for later, the old startup dump waited for a simulated button click on the same UI thread. The new build dispatched the click without formatting the object.
- Checked modern and legacy session saves, restoration after a failed in-memory lookup, stale snapshots, explicit blank pages, existing history, and prior navigation.
- Injected listener and script registration failures in a simulated WebView provider and verified that the first load could still run.
- These checks use test doubles for device-specific behavior. They do not establish real device connectivity or identify a particular device's blocking object.
