# TikTok 48.1.3 compatibility for Hiro 1.0.495

Applies to the original com.zhiliaoapp.musically, 48.1.3 (2024801030), minimum SDK 23 and target SDK 36. The input APK verified with both v2 and v3 signatures. Its SHA-256 is 4836d67b9e7debea0fe4e760fbbb17e49059311eec3578ad05cb1984dd064a10. No APK is included.

The 13 items ending in （TikTok 48.1.3） have separate checks and continue to coexist with the 47.4.3 items. Native contracts for the Home back decision, shared links, layout, scrolling and media controls were resolved on the 48.1.3 build. The old text-hiding choice is opt-in on the new release. The translation and maximum-version-code choices are also off by default. Select Japanese with Metra 0.11.0 Settings. The supplementary table adds 951 translations. Some labels and longer explanations remain in English. Select the upgrade option only to keep an earlier maximum version code, using the same signing key. The SDK 37 option also opts into the other target SDK 37 changes.

## Build from source

Use a JDK 21 with JAVA_HOME set, Python 3, Bash, unzip, and a directory containing:

- desktop.jar, Morphe Desktop 2.3.0-dev.3 (2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce)
- r8.jar, 8.13.17 (d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74)
- android.jar, Android 37.0 r2 (bf1b4387cc7ca94fc6ef684f040d9d16fbf16248e181819f020736ea2053f177)

Run from this directory with the repository's prior OneBack source and the published 1.0.494 bundle:

    bash extensions.sh "$BASE_MPP" "$TOOLS" "$REPOSITORY_ROOT"
    bash build.sh "$BASE_MPP" "$TOOLS" Hiro_Morphe_Patches_v1.0.495.mpp 1.0.495 2026-12-13T12:13:52

Two builds matched at 50,357,978 bytes, SHA-256 e52b3b90519fb61aa96779517ab8448fe52a057eeb736cb7b7351564fa778e0c. DEX merge preserved the preexisting 792 provider classes, adding 64. Unchanged resources and providers were checked against the base. The release workflow reconstructs the same bytes via the versioned zstd delta.

## Validation

Morphe Desktop 2.7.0 with --exclusive --unsigned --validate and the named selections in qa/*.json performed each rebuild. The plain profile has the ten default Hiro features. The combined profile has all 13 and seven Metra 0.11.0 features, including Settings, both seek controls and resource removals. Metra SHA-256 is 6c0dfa5172782782db416579f21e87de9fb1d1745b2c0669a2c91172c7e68696. Both profiles retain the 500,294 original class definitions, preserve the 588 native paths, and pass ZIP CRC and DEX SHA-1/Adler-32 checks. Both output manifests have target SDK 37. The plain profile retains 2024801030, the combined has 2147483647. Native Back gates were inspected on both rebuilt APKs.

The isolated checks cover Back dispatch, shared video routing, Home and comment guards, duplicate scroll hooks, layout transitions, version mismatches, and privacy filter coverage including Metra resource placeholders. The release was checked against the Manager changelog parser and a separate clone and alias matrix. These tests do not measure on-device rendering, actual playback, networking, sign-in, or installation.
