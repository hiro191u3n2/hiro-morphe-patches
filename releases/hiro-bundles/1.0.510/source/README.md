# Instagram 458.0.0.58.163 (386421780)

The 1.0.509 provider skipped IncomingMediaLinks and routed Back to the older Instagram 452 layout. The new provider selects the exact 458 release before the existing 456 route. On 458 it inserts callbacks in seven methods, leaving native overlay handling in front of Home and Reels exit and retaining native behavior on lookup failure. The same two named selections are used. HTTPS post and Reel handling now includes API 28 as the target APK's minSdk. Android 15 or later interprets the relative URI filters. Launch still depends on Android link settings and Instagram's component state.

## Reproduction

Use JDK 21, Python 3 and a tools directory with android.jar, java-base.jar, r8.jar, provider.jar (Morphe Desktop 2.3.0-dev.3 all) and dex-tools-v2.4/lib/asm-9.5.jar. The fixture runner expects javac in that directory. The tool checksums are in toolchain.sha256.

    bash build.sh path/to/Hiro_Morphe_Patches_v1.0.509.mpp /absolute/tools path/to/Hiro_Morphe_Patches_v1.0.510.mpp 2026-12-14T02:13:33
    bash tests/run.sh "$PWD/runtime/Instagram458Back.java" /absolute/tools
    java -jar cli.jar patch --validate --unsigned --save-original=OFF -p path/to/Hiro_Morphe_Patches_v1.0.510.mpp -o patched.apk Instagram.apkm
    python3 verify_links.py base.apk patched.apk

## Verification

Morphe Desktop 2.7.0 merged three modules from build 386421780 and selected both patches by default. Both succeeded, as did DEX compilation and APK rebuilding. Output inspection confirmed the Home, Reels, pager, profile, main activity and both URL handler callbacks. Manifest tests checked the two HTTPS hosts, post and Reel paths, exclusions, alternate hosts, HTTP, attributes and unaffected URL handling. The runtime passed 55 checks with Android API 37 test doubles, including nested viewers, IME, overlays and replaced intents. The other 796 Android provider classes matched the previous release when serialized independently. No Android installation, live network routing or on-device navigation test was performed.

The shared Back name is also used for other apps. Scope its release note to Instagram because both Instagram selections changed. Manager also matches an Instagram installation with an empty saved selection, recorded in the exceptions file. The other applications keep their existing selections.
