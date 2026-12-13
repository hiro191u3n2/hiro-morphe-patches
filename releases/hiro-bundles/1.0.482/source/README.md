# Hiro 1.0.482 • Android 17 MessageQueue

Three default-on selections target X (12.50.0-prod.01 and 12.48.1-prod.01), SwiftKey Beta (9.13.16.4) and Fossify Gallery (1.14.0). Select the corresponding ロックフリーMessageQueueを有効化 entry on the original package. To revert, rebuild from the original with that entry deselected. Existing saved selections may need to be enabled manually.

The resource patch changes targetSdkVersion from 36 to 37. This opts into all Android 17 target-specific changes, including local network restrictions. No permission, startup callback, native library or app code is added. A higher target is preserved. The input package and release are checked even if the patcher skips its own compatibility filters. A renamed X manifest must still declare the X application class to support Piko Clone.

## Build

Use JDK 21 (JAVA_HOME defined), Python 3, Bash and unzip. Put these files under $TOOLS.

| Tool | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | 2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce |
| r8.jar (8.13.17) | d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74 |
| android.jar (API 37.0 r2) | bf1b4387cc7ca94fc6ef684f040d9d16fbf16248e181819f020736ea2053f177 |

    bash build.sh Hiro_Morphe_Patches_v1.0.481.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.482.mpp 2026-12-13T06:26:13

The rebuilt 49,737,513-byte bundle and the reconstruction using the release delta both have SHA-256 d4e46ce2ac7ae26cd12fe682c2071be1e88a7c3d0a34a088d17e3eafe70e0976. All 772 original Android provider classes were preserved by normalized DEX comparison. The JVM catalog grew from 77 to 80 rows and the Android catalog from 83 to 86.

## Validation

Morphe Desktop 2.7.0 validated and rebuilt 15 profiles with the unmodified inputs. For each of the four versions, the queue alone and the queue with independent existing selections yielded target 37. With only the previous selections the target stayed at 36. After ignoring XML line numbers and the target value, each pair of decoded manifests matched. The queue alone preserved all application DEX files. SwiftKey also passed with both previous selections. X 12.50.0 passed with 51 Piko 3.13.0-dev.1 defaults plus seven Hiro patches and again with Clone in reverse provider order. The clone retained its renamed package and target 37.

The patch manager checks covered 23 packages, 92 installed versions and 23,920 badge cases per parser. Another 12,544 checks covered labels, old and current selections, skipped versions and clones. Only the three additions are announced to users of 1.0.481. Device startup, interactions and latency have not been measured.
