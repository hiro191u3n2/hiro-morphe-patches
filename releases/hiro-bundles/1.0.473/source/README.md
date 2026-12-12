# Hiro v1.0.473

This release restores all patch code and resources from v1.0.471. The only changes to that archive are the description, version and timestamp in the manifest. All prior versions remain available in the release history.

Download [v1.0.471](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-v1.0.471/Hiro_Morphe_Patches_v1.0.471.mpp) and run the following with Python 3 in an empty directory containing this script and the downloaded MPP.

    python3 rollback.py Hiro_Morphe_Patches_v1.0.471.mpp Hiro_Morphe_Patches_v1.0.473.mpp 2026-12-12T16:44:10

Expected SHA-256 is `4b17d35ccd072ac326e659d7d39cc4515814c2638b73201dc16432cb95552be6`. The script verifies the source digest and compares every entry. Applying all six patches to Berry Browser 3.84.37 produced the same unsigned APK as v1.0.471. The original startup behavior of v1.0.471 is preserved. Recovery on the affected device is unconfirmed.
