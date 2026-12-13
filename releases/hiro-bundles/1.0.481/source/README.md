# Berry Browser 3.84.37 • Hiro v1.0.481

Select **余分なスタートページを飛ばして戻る1回で終了** on an unmodified 3.84.37 package. The patch keeps its v1.0.480 name. All other selections remain independent.

## Behavior

The previous release covered system Back in p80.b. The single-finger swipe handler in a7 can also dispatch an action directly to BrowserActivity.R0. Go Back reaches BrowserActivity.s0 through S0, bypassing p80.b. Version 1.0.481 applies the same exit test to this route, including toolbar Go Back on the active tab. Other commands and confirmation continuations retain their prior behavior.

- When the preceding entries consist only of the internal start page or plain about:blank, request Berry's own Quit action once. The same applies to a direct landing with no back history. The enabled patch takes priority over a Go Back binding's fallback for an empty history. Berry's exit and data-clearing preferences apply.
- With a previous web page behind intervening placeholders, U0 uses Berry's E0 relative history navigation to the nearest HTTP or HTTPS entry, preserving its URL and the forward stack. Normal back steps use the original code.
- A blank item with a nonblank original URL, blocked pages, fragment changes, duplicate web URLs and custom HTTP home pages retain normal history semantics. No history is erased or reloaded by the helper. No site or timing rules are used.
- Skip the exit override for private or protected tabs, pending navigation, ambiguous history, or other open content. The two-tab exception requires a live, unused start tab without back or forward history.
- A blank screen does not identify the underlying history URL. Tests verify the two navigation paths, not the exact history of a particular device.

## Build

Use JDK 21, Bash, GNU coreutils, unzip and Python 3.

    bash build.sh Hiro_Morphe_Patches_v1.0.480.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.481.mpp 2026-12-13T05:55:41

Output size is 49732370 bytes. SHA-256 is `40ae6095a945381b09414a909f07265ad4af5c0c9093d1fdff40ad072013623d`.

| File in the tools directory | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | `2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce` |
| r8.jar (D8 8.13.17) | `d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74` |
| java-base.jar | `b920fdded3cb3b0d201e91c54e4cd479b05f75586d538da4b62607cc3ed730a8` |
| android.jar | `d9eb9da824d9e247a352f570f01e1169e725b2954bca9e283a71786c59b59f9a` |

## Checks

- The MPP rebuilt identically and the delta restored the verified bytes. The Android provider retains 768 unrelated classes. Bundle catalogs are unchanged.
- Morphe CLI 2.7.0 validation and rebuild passed on the 3.84.37 split package with all seven selections, without MessageQueue, with this selection alone and with this selection disabled. Disabling it gives a byte-identical APK to the same configuration on 1.0.480.
- With all seven applied, 9,276 classes were identical after DEX normalization. Only p80, BrowserActivity and StartPageHistory changed. Other APK differences were confined to the corresponding DEX files and baseline profiles.
- Extracted DEX methods tested on the JVM with mock WebViews, actions and tab state. The system Back matrix covered 3,483,648 cases. In 110,592 activity calls, 80 selected Quit and 864 jumped to the expected web entry. The other 109,648 retained their previous behavior. A combined dispatch simulation covered 31,104 cases.
- tests/HistoryTest.java uses JUnit 4.13.2 and Robolectric 4.18.1 on API 37. All 27 scenarios passed on source and translated DEX. The shadow uses a range check for canGoBackOrForward. No physical device or live Chromium session was used for these tests.
