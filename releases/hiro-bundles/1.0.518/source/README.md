# Hiro 1.0.518 · MX Player Pro 1.93.4 (2001002584)

This release restores the picture processing and interpolation from 1.0.516. This brings back the fine texture and motion estimation changes that were reverted in 1.0.517. The only selection affected by this update is HW+の画質設定とGPU輪郭補正（S26 Ultra） for com.mxtech.videoplayer.pro.

The 1.0.516 controls, including comparison, super-resolution, the adaptive 120 fps target and thermal safeguards, are retained. Reapply to the original package with the existing signing key if moving from 1.0.517. Manager can flag the cumulative history when skipping 1.0.517 from 1.0.516. No change to playback is needed if already using 1.0.516.

## Reproduce this release

Run from this folder with both original release MPPs in the current directory. Use a fresh output path.

    python3 restore.py Hiro_Morphe_Patches_v1.0.516.mpp Hiro_Morphe_Patches_v1.0.517.mpp Hiro_Morphe_Patches_v1.0.518.mpp

Both inputs are hash-pinned. The script checks that changes between the inputs are confined to the manifest, classes.dex, MxPlaybackPatch.class and Payload.class. It restores the complete 1.0.516 payload and sets the new version, description and timestamp in the manifest. Every other member must match 1.0.516 byte for byte. To compile the intermediate 1.0.516 package, use build.sh as described in [the original build notes](BUILD-516.md). The Java sources, shader tests, build.sh, pack.py and tests.json in this directory are an exact snapshot of 1.0.516. The historical measurements refer to that version.

## Verification

Two independent repacks and the zstd delta round trip from 1.0.517 produced 50,275,895 bytes with SHA-256 e5bc18fd4c548d76ac40baa89167738256598fb191f2f250b01d73b60dd4d18c. All 569 non-manifest members matched 1.0.516. The Android catalog and the JVM catalog each match their respective prior catalog.

Morphe Desktop 2.3.0-dev.3 applied both releases side by side to the original 1.93.4 split package with arm64 and xxhdpi. Unsigned outputs in each pair were byte-identical. ZIP CRCs, DEX checksums, DEX signatures, selected patch sets and 19 native libraries were checked.

| Selection | Patches | DEX class count | Identical output across 1.0.516 and 1.0.518 |
| --- | ---: | ---: | --- |
| Picture only | 1 | 15,393 | Yes |
| Default | 10 | 15,400 | Yes |
| All | 11 | 15,401 | Yes |

The Manager update rules passed 40,704 selection checks across 23 packages and 128 installed versions, plus 5,960 checks covering clones, skipped versions and saved choices. No device installation, viewing, thermal or frame rate tests were performed for this release.
