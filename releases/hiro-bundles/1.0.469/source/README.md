# Berry Browser 3.84.37

This change adds one supported version to the Instagram provider. The source is based on `releases/hiro-bundles/1.0.427/src/InstagramPostLinkPatch.java`. The build first removes the new version in a temporary copy and checks that compiling it produces exactly the original JVM provider. It then builds the updated JVM provider and transplants only its static initializer into the Android provider. The DEX merge verifies that restoring the previous initializer reproduces every original DEX definition. The runtime extension remains unchanged.

## Rebuild the three replacement entries

Use Python 3, JDK 21 and the listed build dependencies. The input is the published Hiro 1.0.468 bundle. No Berry APK is needed to build the provider.

```sh
python3 build.py --base Hiro_Morphe_Patches_v1.0.468.mpp --tools "$TOOLS" --output overlay
```

The output directory mirrors the paths in the MPP ZIP archive. Release packaging handles the bundle manifest and Manager catalog separately.

| File in the tools directory | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | `2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce` |
| r8.jar (D8 8.13.17) | `d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74` |
| java-base.jar | `028c429a6435d5ac3e669d66fcb40097aae938c221a26bfffedf26c651efb7a8` |
| android.jar | `4566663c3876e022b4fa4ced8c8697c4ab1688267f090114fd92d027b32e619b` |

## Assemble the release

Run the following command after generating the overlay.

```sh
python3 pack.py Hiro_Morphe_Patches_v1.0.468.mpp overlay Hiro_Morphe_Patches_v1.0.469.mpp 2026-12-12T14:20:44
```

The expected SHA-256 is `838da673d6967c96b5963e33a3ffba60d19195fc0a19b653847b28d42ee8fc23`.
