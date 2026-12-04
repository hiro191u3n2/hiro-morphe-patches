# Observation, sunset and offline redraw verification

| Input | SHA-256 |
| --- | --- |
| Aggregate patch v1.0.448 | `d092d585e938fa6e54ab9bf9e89aebc6e6566c7a5c8b89ed1d648944a9d6ee00` |
| Signed Yahoo!天気 11.39.0 test APK with all five selections | `74368bf5ca60152ac2d48f7b64251c2535f613dcdcc942babb86b54ba7abb4f0` |

The Android 16 and Android 17 harnesses compile the production runtime sources, load the signed APK's resources and substitute controlled responses at the app-private ABI boundary. Each JUnit case runs once per SDK. Separate DEX checks below inspect the signed application's actual instructions and registers.

| Suite | Android 16 | Android 17 | Coverage |
| --- | ---: | ---: | --- |
| DataOrderingTest | 2 | 2 | A late first response cannot restore a missing day. Duplicate forecast days keep the newer revision regardless of list order. |
| LiveObservationTest | 7 | 7 | Exact 60-minute limit, Japan midnight, future and out-of-order readings, separate forecast and observation failures, partial measurement success, changed configuration, same-name municipalities and a location change during the native merge. |
| Existing SunsetDataTest from v1.0.445 | 5 | 5 | Japan-local forecast date and time, persistent cache, missing forecast fields, overnight rollover and location identity. |
| OfflineDrawTest | 4 | 4 | Separate pending work identities, multiple placed widget IDs, delayed jobs after removal, unrelated provider, screen-off cancellation, absent network information, denied access, unvalidated link and reconnection before execution. |

The signed worker returns the original Glance suspension marker on a local redraw. Synchronous completion and successful resumption go to the original WorkManager success result, while errors still follow the stock coroutine path. The marked branch checks primary-screen eligibility, network validation and the provider's current widget IDs before it calls the Glance invalidation method. It has no calls to the native weather repositories or location resolver. The distinct connected update can stay pending during local work.

The stock transaction replay clears both cached sources on a network failure at an age of 30 seconds. The patched transaction retains valid readings from the same municipality for up to 60 minutes, preserving their original timestamps. On a new composition, expired readings display the configured missing-value state. The DEX comparison checked 204 original instructions and their branch destinations after accounting for the three injected calls.

The original scheduled LiveWorker invokes the update and sunset hooks without opening a weather Activity. A first installation still needs a successful forecast for the selected municipality before it can show a sunset. The tests cover Android framework behavior with controlled time and network and the original signed bytecode. They do not include a physical Samsung launcher, real location fix or live weather response. Android can defer pending work or retain an already delivered widget image until the next composition.

## Reproducing the DEX checks

Compile `Scan.java` with Java 17+ and a classpath containing the Morphe dexlib2 implementation. Set `SCAN_CP` to the scanner classes and that implementation, `BASE_APK` to a user-provided stock 11.39.0 APK and `PATCHED_APK` to the patched test APK. From the QA directory run the following in a temporary workspace.

```sh
java -cp "$SCAN_CP" Scan "$BASE_APK" 'Liu0;' invokeSuspend > original.txt
java -cp "$SCAN_CP" Scan "$PATCHED_APK" 'Liu0;' invokeSuspend > patched.txt
python3 data/replay-stock-expiry.py original.txt
python3 data/check-live-transaction.py original.txt patched.txt
python3 offline/verify-offline-dex.py "$PATCHED_APK"
```
