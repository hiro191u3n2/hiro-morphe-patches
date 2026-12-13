# Hiro 1.0.484

## MX Player Pro 1.93.4 (2001002584)

The new default-on selection フォルダ・動画一覧のタイトルの欠けを修正 moves window inset handling to the common outer RelativeLayout of the folder and video lists. This keeps the full height of the title when opening a folder or returning to the list. It does not change playback activities. The edit checks the original method and registers, adds two instructions and detects a previous application. The separate Android 17 MessageQueue selection still targets 37.

## TikTok 47.4.3 (com.zhiliaoapp.musically)

The optional 旧パッチ版の上書き用にバージョンコードを維持 selection is off by default. Use it only to update an existing installation that already uses version code 2147483647. The standard code 2024704030 is lower, even though the displayed version is identical. Future updates must also retain the maximum code. Use the same signing key. Signing conflicts cannot be resolved by adjusting the version. The option runs at finalization and is idempotent with Metra's Hide Play Store update offer. It leaves the package name, app data location, display version, SDK and permissions alone.

## Build

Use JDK 21 (JAVA_HOME defined), Python 3, Bash and unzip. Put these files under $TOOLS.

| Tool | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | 2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce |
| r8.jar (8.13.17) | d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74 |
| android.jar (API 37.0 r2) | bf1b4387cc7ca94fc6ef684f040d9d16fbf16248e181819f020736ea2053f177 |

    bash build.sh Hiro_Morphe_Patches_v1.0.483.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.484.mpp 2026-12-13T07:54:16

The two builds and the reconstruction from the release delta match at 49,749,899 bytes, SHA-256 9edc14018dd988f364e5e5734ddd5c4b9ab3f5da3bafaa92d51ec447c345e289. The build checks the 774 unchanged Android provider classes by normalized DEX comparison. It adds two providers. The JVM catalog has 86 rows, and the Android catalog including label aliases has 92.

## Tests

Morphe Desktop 2.7.0 validated and rebuilt all 11 profiles in tests.json. These unsigned outputs are local test inputs. No device installation, login, signature match on a phone, playback or on-device UI was tested.

* M-old, M-all, M-default, M-alone and M-queue cover the previous two selections, all three, defaults, just the title fix and the fix with MessageQueue. The complete three-part APKS included arm64. The title fix preserved the manifest and native libraries. Reapplying it to the output left exactly one setFitsSystemWindows call on the list root.
* InsetsTest.java uses JUnit 4.13.2 and Robolectric 4.18.1 on JDK 21. The layout model uses a platform Toolbar standing in for AppCompat. It exercises 128 measurements across APIs 36 and 37, two inset policies, eight system bar transitions and four label changes. An additional local run used the toolbar XML and theme from the patched application with the same platform Toolbar substitution.
* T-plain and T-both compare MessageQueue without and with the update selection. Of 23,398 file entries, only AndroidManifest.xml differed and its only decoded change was versionCode. T-single tests the update selection without MessageQueue. T-metra also uses all existing TikTok selections and Metra 0.9.0-dev.1 Settings. T-double and T-reverse add Hide Play Store update offer in both provider orders. All update cases retained the maximum version code.
* Run the version guard tests with the built bundle and provider on the classpath.

    javac -proc:none --release 11 -cp "$MPP:$TOOLS/provider.jar" -d tests UpdateCodeTest.java
    java -cp "tests:$MPP:$TOOLS/provider.jar" app.hiro.lockfree.patches.UpdateCodeTest

The pinned and current Manager parsers passed 25,568 checks each. Another 36,784 checks covered aliases, clones, saved selections and skipped releases. Only MX Player Pro and com.zhiliaoapp.musically receive a badge from 1.0.483.
