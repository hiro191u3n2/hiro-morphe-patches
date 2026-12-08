# X 12.48.1 support in Hiro Morphe Patches 1.0.464

The six selected X patches are supported on `com.twitter.android` version `12.48.1-prod.01` / ARM64 version code `312481001`. The original base APK declares minSdk 32 and targetSdk 36. The older supported-version paths remain in their existing providers.

The retired X entries are Piko Japanese translation, the legacy 12.19.1 timestamp patch and the generic back/recents patch. The generic patch keeps its other application compatibility entries. Both JVM and Android provider inventories are checked, and the embedded Manager catalog is regenerated.

## Build

The build consumes the published 1.0.463 bundle. It compiles the provider source, rewrites the generic patch's X compatibility entry, merges the provider DEX and checks retained definitions and ZIP entries. Runtime builders exclude their compile stubs from their output.

```sh
python3 time/build_runtime.py --tools "$TOOLS" --output assets/extensions/newx_absolute_time_1248.mpe
python3 back/build_runtime.py --tools "$TOOLS" --output assets/extensions/newx_back_exit_1248.mpe
python3 build/build.py --tools "$TOOLS" --base "$BASE_463" \
  --base-version 1.0.463 --version 1.0.464 \
  --stamp 2026-12-08T09:45:00 --out "$OUTPUT"
```

## Inputs and verification

| Input | SHA-256 |
| --- | --- |
| Original X base APK | `86f803d5ce3eb0f686cc476fd17c32472b9df68d6ef324ae3d2d0976e7a257e1` |
| Piko 3.12.0-dev.9 | `54834f06f6084f0dd6f3f97dae61ccd5b25900fe34063d2b0346cf3a319501a8` |
| Base Hiro 1.0.463 | `31c618475117ce8f5e9c105c54c969d0431d2d92f38d4ca6b554136d6c92fe6d` |
| Morphe provider tool JAR | `2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce` |
| Morphe Desktop 2.6.3 CLI | `21f8c7a3f92a809d1d0f1927e6cd132eb3c0b5cc044341f55a3892ae90254628` |
| D8 8.7.18 | `badba8e0fd96dc9f41f53a0686f20fc08f1172a9816461fec13b6635b7c883fa` |

Focused tests load the original APK and verify the target instructions, branch destinations, register operands and runtime links. Host tests exercise time formatting, root navigation and browser-return behavior. The combined application runner selects Piko's compatible defaults plus the six Hiro entries, with an optional reverse-order clone configuration.

Piko 3.12.0-dev.9 declares minSdk 29 for this original APK. Morphe Desktop reports this metadata mismatch against the original minSdk 32 while completing patching and rebuilding. The six Hiro entries declare 32. Device UI behavior has not been tested.
