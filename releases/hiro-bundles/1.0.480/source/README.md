# Berry Browser 3.84.37 • Hiro v1.0.480

Select **余分なスタートページを飛ばして戻る1回で終了** on the original split package. Existing selections remain available separately.

The committed Back callback checks overlays, pending commands, text selection and long presses before choosing an action. The hook covers default Back and explicit Go Back on either edge and the button. Cancelled gestures, other bindings, private mode, protected tabs and ordinary page history retain Berry's handling.

When only the internal start page or no previous page remains, dispatch Berry's native Quit command (89) once. A second live tab counts as empty only when it holds an unused internal start page without previous or forward entries. A real tab, pending URL or uncertain state retains the standard behavior. There is no direct history deletion. Berry's existing exit and data cleanup preferences apply.

## Build

Use JDK 21, Bash, GNU coreutils, unzip, Python 3 and the tools below.

    bash build.sh Hiro_Morphe_Patches_v1.0.479.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.480.mpp 2026-12-12T20:20:45

Output size is 49729170 bytes. SHA-256 is `c0a9ed075f69b06db0545e1ee32dfdabb52fc7bba4345adc95135b8bc37190d5`.

| File in the tools directory | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | `2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce` |
| r8.jar (D8 8.13.17) | `d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74` |
| java-base.jar | `028c429a6435d5ac3e669d66fcb40097aae938c221a26bfffedf26c651efb7a8` |
| android.jar | `4566663c3876e022b4fa4ced8c8697c4ab1688267f090114fd92d027b32e619b` |

## Verification

- All seven selections applied to the 3.84.37 split package and the APK rebuilt. Also rebuilt with MessageQueue off, with only the new selection, and with it disabled. Disabling it yielded the same APK as 1.0.479. The 3.84.27 output also matched the previous version byte for byte.
- Compared normalized DEX and baseline profiles. Only the Back callback class changed and one history helper was added. All 768 existing provider classes were preserved.
- Compared extracted callbacks using dex2jar and mocked WebViews, native action dispatch and tab data under JVM verification. Of 1,085,910 combinations, 880 switched to exactly one native Quit call. The remaining 1,085,030 retained their previous behavior. Cases covered both edges, button, menus, real history, empty start tabs, multiple tabs, private mode and pending navigation.
- 23 API 37 Robolectric tests passed for history handling, startup, tabs and navigation. Tests cover dispatch of Quit. No physical device transition has been verified.
- [Independent reproducible build](https://github.com/hiro191u3n2/hiro-morphe-patches/actions/runs/49023177541) matched the tested binary.
