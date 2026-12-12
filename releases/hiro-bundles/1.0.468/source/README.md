# X 12.50.0-prod.01 for Hiro Morphe Patches 1.0.468

The six existing entries target com.twitter.android, arm64-v8a build 312500001, minSdk 28. Older implementations and runtime extensions come from Hiro 1.0.467. The retired X entries stay removed.

The release changes post dates, UI options, numeric counts, video deep links, back navigation and retention of saved For You exclusions. The UI options require a Piko NewX selection that includes its settings. Refresh rate is a request to Android. The category patch preserves the native manual reset and save operations.

## Build

Run from this directory in a checkout of the repository with Java 21, Python 3, zip and the tool hashes in qa/verified.json. Set TOOLS to the tool directory, BASE to Hiro 1.0.467, APK to the original base APK, and PIKO to Piko 3.13.0-dev.1. Use Morphe Desktop 2.3.0-dev.3 for provider.jar and 2.7.0 for cli.jar and morphe.jar. D8 is 8.13.17. The runtime builders exclude app and platform stubs.

```sh
java build/MakeJavaBase.java "$TOOLS/java-base.jar"
python3 time/build_runtime.py --tools "$TOOLS" --output assets/extensions/newx_absolute_time_1250.mpe
python3 back/build_runtime.py --tools "$TOOLS" --apk "$APK"
python3 build/build.py --tools "$TOOLS" --base "$BASE" --base-version 1.0.467 --version 1.0.468 --stamp 2026-12-12T06:16:39 --out out
```

The exact archive can also be reconstructed using the parent directory's delta.zst with zstd --long=26 --patch-from="$BASE" -d. The parent release manifest records the SHA-256.

## Verification

Use qa/patch_selected.py with --apk, --cli, --bundle, --piko and --out. The combined profile uses Piko's 51 compatible defaults plus six Hiro patches. Add --name reverse-clone --reverse-order --clone for the 58-patch build, and --name solo --hiro-only for the five independent patches. For the reference output apply qa/piko51-defaults.json to the original APK with Piko alone.

Run `bash qa/check.sh OUTPUT_DIR BUNDLE PIKO_REFERENCE_APK` with the original base.apk in this directory, tools/cli.jar and a tools/javac command available. The time test compares against the Piko reference for combined builds because Piko edits the shared author color. See qa/verified.json for the three results. Piko declares minSdk 29 while the input declares 28. Hiro declares 28. No device test or signing was performed.

The Manager parser recognizes NewX as an application name inside quoted patch titles. The exceptions file records matching for that alias with empty selections or selections retired before this release. The six current selections are all changed.
