# Hiro 1.0.483 • Android 17 MessageQueue

Each app has an independent, default-on ロックフリーMessageQueueを有効化 selection. Check saved selections before patching. Rebuild from the original input with the option disabled to revert.

| App | Supported version | Original target | New target |
| --- | --- | --- | --- |
| TikTok (com.zhiliaoapp.musically) | 47.4.3 | 36 | 37 |
| Amazon Shopping | 32.19.0.100 | 36 | 37 |
| MX Player Pro | 1.93.4 | 35 | 37 |
| Yahoo!天気 | 11.39.0 | 36 | 37 |

The platform enables the lock-free MessageQueue for apps targeting API 37 on Android 17. Other target-specific changes also apply, including local network restrictions. MX Player Pro may lose access to NAS or casting. MX activities rely on legacy back handling, so the patch sets enableOnBackInvokedCallback to false for target 35 only if the application has no explicit setting. The new patches request no permissions and inject no app code. They preserve higher targets.

## Build

Use JDK 21 (JAVA_HOME defined), Python 3, Bash and unzip. Put these files under $TOOLS.

| Tool | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | 2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce |
| r8.jar (8.13.17) | d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74 |
| android.jar (API 37.0 r2) | bf1b4387cc7ca94fc6ef684f040d9d16fbf16248e181819f020736ea2053f177 |

    bash build.sh Hiro_Morphe_Patches_v1.0.482.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.483.mpp 2026-12-13T07:26:20

The two independent builds and the release delta reconstructed the same 49,742,084 bytes with SHA-256 c9cdde0e4910c7fb73123d4e8368b02fa1d5ecdaf73665a1e69c163cb6d9c09a. The build checks all 773 previous Android provider classes by normalized DEX comparison and verifies the 84-row JVM catalog. The Android catalog contains 90 rows including application aliases.

## Validation

Morphe Desktop 2.7.0 rebuilt the 15 successful profiles in tests.json. The six solo profiles cover the original bases, a merged TikTok and Amazon with the Amazon v1.23.1 patches. AAPT2 decoded manifests and SHA-256 hashes of application DEX files matched within each solo and combined on/off pair, apart from the target and the MX back flag. No timing, login, media playback, widget refresh or other device behavior was tested.

* T and TC use TikTok. The existing shared-link patch needs the additional DEX splits. The merged input retained all 44 original DEX files. Eight independent Hiro patches passed with the option on and off. T-withMetra also includes the existing Japanese settings patch and its Metra 0.9.0-dev.1 Settings dependency.
* A is the original Amazon app with just the queue selection. AM uses the Amazon v1.23.1 input required by the existing review count patch. The existing review patch rejects the original base with or without the queue selection.
* M uses the MX base for solo and the complete three-part APKS with the existing folder tag patch for the combined profiles.
* Y includes six existing Yahoo!天気 selections in the combined cases.

Run the additional 28 manifest checks with the built bundle and provider on the classpath.

    javac -proc:none --release 11 -cp "$MPP:$TOOLS/provider.jar" -d tests ManifestTest.java
    java -cp "tests:$MPP:$TOOLS/provider.jar" app.hiro.lockfree.patches.ManifestTest

The pinned and current Manager parsers passed 24,924 cases each. Another 24,480 checks cover aliases, clones, previous selections, skipped releases and the second TikTok package. From 1.0.482 the four target packages receive an update badge. The separate com.ss.android.ugc.trill package does not.
