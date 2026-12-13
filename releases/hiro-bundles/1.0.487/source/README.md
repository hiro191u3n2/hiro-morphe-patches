# Hiro 1.0.487

## TikTok 47.4.3 (com.zhiliaoapp.musically)

Enable スクロール中の文字とアイコンの描画を安定させる on the original app. This selection works independently of the 1.0.486 position correction. Both can be enabled. To keep text visible, leave フィード左下の文字・再投稿欄を非表示（TikTok 47.4.3） off.

* The vertical pager normally has an optional swipe optimization that temporarily hides the outgoing cell's UI. The new selection keeps that option off. The pager still processes gestures, and the patch does not force hidden views to appear.
* Temporary scroll layers can be registered separately for the caption, author, comments, share button, like button, favorites, music and avatar. Masking the eight registration bits keeps those elements on the regular drawing path. Higher bits remain intact. The video renderer and hardware acceleration setting are unchanged.
* When the recognized Metra transparent bar implementation is present, select its existing layout that reserves the tab area. This avoids an interval in which the lower spacer has disappeared and the new widget position has yet to be applied. The transparent background and floating option remain selectable. The area behind the tabs may show the underlying background instead of the video. Unknown optional implementations are skipped.

## Build

Use JDK 21 with JAVA_HOME defined, Python 3, Bash and unzip. Put these files in $TOOLS.

| Tool | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | 2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce |
| r8.jar (8.13.17) | d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74 |
| android.jar (API 37.0 r2) | bf1b4387cc7ca94fc6ef684f040d9d16fbf16248e181819f020736ea2053f177 |

    bash build.sh Hiro_Morphe_Patches_v1.0.486.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.487.mpp 2026-12-13T08:58:43

Two builds and a reconstruction from the release delta match at 49,791,610 bytes with SHA-256 f49fcccefc978e3d00c5aed5bb2d1eade9409f3c1dce7d9bf601793ce6732cfd. The build compares all 781 existing Android provider classes by normalized DEX and adds a single provider. The JVM catalog has 91 entries and the Android catalog has 97 including aliases.

## Verification

* Morphe Desktop 2.7.0 rebuilt five unsigned profiles with validation enabled. tests.json lists the selections and manifest checks. The swipe profile uses the new selection alone. A second application of that selection adds no duplicate instructions. The final and reverse profiles use the previous correction and Metra Settings in opposite source orders with the old hide selection off and on respectively. The overlays profile also tests Metra Hide video overlays without the earlier correction. The combined profiles retain target SDK 37 and version code 2147483647. For the final profile, the manifest matches the 1.0.486 control.
* PagerSlice extracts the pager setter, the field reads guarding the two callbacks and the registration mask operations from a local APK. Run PagerCheck on the Enjarify output. Both callbacks stayed off in 32 of 32 enable requests and 32 of 32 disable requests. The eight flags were filtered in 2,048 input combinations while the other 48 bit checks were unchanged.
* For the transparent bar, verify-bar.sh extracts the relevant methods into a local test fixture and runs native Canvas tests using Enjarify, JUnit 4.13.2 and Robolectric 4.18.1. Run with false for the 1.0.486 control and true for this release, using separate output folders and Metra 0.9.0-dev.1 with the previous correction enabled. The reset takes place after the first position correction. Under this simulated timing, 160 of 160 cases misplaced the controls before the change, zero after it. At 106 pixels the counts were 32 and zero. A separate test confirmed that the two offsets no longer compound at 420 dpi on APIs 36 and 37. Background and floating state transitions also passed.
* The pinned and current Manager parsers passed 27,354 checks each. Another 49,448 classifications cover aliases, clones and skipped versions. Only com.zhiliaoapp.musically is newly flagged since 1.0.486.

These are isolated code and rendering checks. They do not establish how often any particular configuration triggers this behavior on physical devices.
