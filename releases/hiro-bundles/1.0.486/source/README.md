# Hiro 1.0.486

## TikTok 47.4.3 (com.zhiliaoapp.musically)

The new default-on selection is スクロール時の左下の文字のちらつきを防ぐ（TikTok 47.4.3）. To keep names and captions visible, leave フィード左下の文字・再投稿欄を非表示（TikTok 47.4.3） off. All previous defaults and target versions are unchanged. Apply to the original app with the same signing key and update settings as before.

Both inflation paths use the same feed overlay constructor. The extension listens for layout changes on that container. It watches the panel and parent IDs, width, orientation, previous bottom and remaining clearance. When the panel abruptly extends into the bottom area by one bar height, it offsets the extra displacement until the layout recovers. The correction expires automatically if the new layout persists. The listener releases its own adjustment on detach and respects independent animation. It never hides text or retimes video playback.

With a recognized Metra extension, one additional call runs before the active widget lift. If a recycled layer has been reset to zero and the stored negative offset still matches the desired lift, the original writer can apply that lift immediately. The reset path, nonzero translations and transparency setting remain untouched. Unknown optional method shapes are skipped. This change does not require Metra.

## Build

Use JDK 21 with JAVA_HOME defined, Python 3, Bash and unzip. Put these files in $TOOLS.

| Tool | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | 2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce |
| r8.jar (8.13.17) | d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74 |
| android.jar (API 37.0 r2) | bf1b4387cc7ca94fc6ef684f040d9d16fbf16248e181819f020736ea2053f177 |

    bash build.sh Hiro_Morphe_Patches_v1.0.485.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.486.mpp 2026-12-13T08:36:09

Two builds and a reconstruction from the release delta match at 49,785,408 bytes with SHA-256 b99a4ff4e9c6e1b6a50f5cd7e6a3a7abe6c77f4519afa0626484a3ee0d10a0a7. The build checks all 779 existing Android provider classes by normalized DEX comparison. The new provider and its extension supplier add two classes. There are 90 JVM catalog entries and 96 Android entries including aliases.

## Checks

* Morphe Desktop 2.7.0 rebuilt seven unsigned local profiles with validation enabled. tests.json lists selected patch names, inserted call counts, target SDK and version code. The old profile was a compatibility check on a previously patched copy. Its selection list covers only this test run. On the original input, single and hidden verify the two visibility choices. The metra and reverse profiles include MessageQueue, the optional maximum version code and Metra Settings in opposite provider orders. The overlays profile exercises Hide video overlays. The off control verifies the absence of both calls. The metra and off manifests match. Outside DEX, signatures and regenerated baseline profiles the files match by entry size and CRC.
* FeedPositionTest uses JUnit 4.13.2 and Robolectric 4.18.1 with native graphics, APIs 36 and 37. Twelve tests passed. They cover 160 and 420 dpi, anchor removal, temporary loss of a tab or navigation inset, reuse, a permanent change, a moving parent, resizing, landscape, other IDs and existing translations.
* MetraRuntimeTest compares the isolated lift implementation with the same implementation after patching. Slice.java takes a destination DEX and one or more local DEX inputs. Use the original extension for v0 and the DEX files defining the patched overlay and FeedPosition for v1. Convert the two slices with Enjarify and run JUnit with one slice on the classpath and -DmetraVariant=v0 or -DmetraVariant=v1. The test forces a zero translation after a previous lift and checks the first correction pass. Across both APIs, the baseline missed 160 of 160 simulated resets and the patched version missed zero. This covers five offsets, including 32 cases at 106 pixels. No third-party DEX or APK is included.
* The pinned and current Manager parsers each passed 26,880 checks. An additional 45,656 classifications cover aliases, clones and skipped releases. Only com.zhiliaoapp.musically is newly flagged from 1.0.485.

The tests do not measure the app on a physical device or establish which layout path a particular phone uses.
