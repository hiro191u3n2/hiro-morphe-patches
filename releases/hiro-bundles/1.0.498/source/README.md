# Hiro 1.0.498 · TikTok 48.1.3

This update fixes a conflict between the global TikTok Back patch and Feed tab navigation from TikTok 0.11.0. The latter adds BackExit calls to the home helper and StartPage calls to the refresh strategy. The original 1.0.497 check rejected the first change. Matching both whole-method digests identifies the combined layout before any edits. Three additional instructions precede the tutorial branches and cleanup, so OneBack uses the corresponding offsets and preserves all five navigation calls. The original helper insertion point follows the comment and home interception checks.

The other 25 method fingerprints and the version and ABI requirements are unchanged. Unknown or partial changes remain errors. The thirteen global TikTok 48.1.3 selections, ten defaults, all extensions, and the names and defaults of other apps are unchanged.

## Build

Use JDK 21, Python 3, Bash, unzip and the tool JARs listed with hashes in the 1.0.495 source README. With JAVA_HOME set, run from this source directory.

    bash build.sh Hiro_Morphe_Patches_v1.0.497.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.498.mpp 1.0.498 2026-12-13T15:30:21

Two builds and the delta reconstruction matched at 50,127,246 bytes, SHA-256 3e090720fe9aa339904070c186526e35b286440e978902d45dbafaafc2d45ac1. Only the manifest, classes.dex and TikTokBack4813Patch.class changed among 571 archive entries. Normalizing the DEX confirmed the other 796 classes outside the rebuilt provider group are identical.

## Verification

Use Morphe Desktop 2.7.0 with Patcher 2.9.0. Set MORPHE_CLI to the desktop JAR, HIRO_MPP to the release and METRA_MPP to the TikTok 0.11.0 MPP. The APK and external bundles are separate inputs.

    bash qa/test-back-metra.sh test original.apk
    bash qa/test-back-metra.sh output combined.apk

On global 48.1.3 (2024801030), the original failure in LX/04N1;->onBackPressed()Z reproduced with 1.0.497, Settings and Feed tab navigation. The same selection applied and rebuilt with 1.0.498 using --unsigned --validate. The rebuilt APK retained all 500,294 source classes and 588 native libraries. The DEX audit verifies both navigation methods and the SAF entry. Running the two navigation transformations in either order produces identical results. The fixture rejects two partial layouts, eight instruction mutations and the old version.

Manager's unscoped matching recognizes the word TikTok inside the full patch name, including for a second app using the same label. The scoped history line identifies the global package by its musically segment. This also flags other selections within that package. The ledger records only OneBack as changed. Both Manager parser tests include alternate labels, clone names, same-version and skipped updates.

No device installation, gesture test, or runtime check of the recent apps list was performed.
