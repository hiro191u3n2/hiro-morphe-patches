# Hiro v1.0.472

This release restores all patch code and resources from v1.0.469. The only changes to that archive are the description, version and timestamp in the manifest. Versions 1.0.470 and 1.0.471 remain available in the release history.

Download [v1.0.469](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-v1.0.469/Hiro_Morphe_Patches_v1.0.469.mpp) and run the following with Python 3 in an empty directory containing this script and the downloaded MPP.

    python3 rollback.py Hiro_Morphe_Patches_v1.0.469.mpp Hiro_Morphe_Patches_v1.0.472.mpp 2026-12-12T16:32:03

Expected SHA-256 is `042302df969df37efd7ac6808a7bd499d2c495b744e97edf9e8d2a1add70084a`. The script verifies the source digest and compares every entry. Applying all six patches to Berry Browser 3.84.37 produced the same unsigned APK as v1.0.469. This restores the behavior of the earlier version, including any startup issues.
