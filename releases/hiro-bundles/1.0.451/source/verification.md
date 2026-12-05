# Volume Ace 3.8.4 (118) follow-up verification

Release `Hiro_Morphe_Patches_v1.0.451.mpp` · 49,430,333 bytes · SHA-256 `9381e23766000808350fddc8d31e07d363d504edd7a2c01506ef36d1caaa0975`.
Applied and signed split APK · 1,988,747 bytes · SHA-256 `f5bce97980a6b4c557548be2a4b3cbe740c038021d1655d1e9420ed7b3d2511f`.

The inspected APK is a private verification input/output. The public release contains the patch, regression tests and build sources.

## Test results

| Test group | Android 15 / API 35 | Android 17 / API 37 |
| --- | ---: | ---: |
| core | 21 passed | 21 passed |
| edge | 2 passed | 2 passed |
| sixRealRows | 1 passed | 1 passed |
| blackSurface | 1 passed | 1 passed |
| FollowMonitorTest | 5 passed | 5 passed |
| LegacyRestoreTest | 7 passed | 7 passed |
| RecoveryRaceTest | 3 passed | 3 passed |
| WidgetDisplayAuditTest | 5 passed | 5 passed |

Runtime, rendering and recovery tests passed 45 on API 35 and 45 on API 37.

API 37 packaged-DEX tests passed 15 cases using the patched application service, editor, boot receiver and original widget providers.

## Regression scenarios

- Percentage display matches stock alarm/call slider minimums. Muting, partial/full updates, locale and accessibility labels, and multiple simultaneous widget instances were exercised.
- A failing widget update is isolated to the affected instance. A failed initial one-shot bind when live monitoring is disabled has a bounded one-second retry.
- The monitor reconnects temporarily unavailable screen/audio/route callbacks in the same session, respects screen-off through a racing rebind, and recovers promptly after a transient volume read failure.
- Removing then immediately re-adding a widget, a delayed service teardown, a denied replacement and overlapping accepted startup/retry commands were tested.
- The packaged APK exercises individual volume knob edits, ring policy refusals, independent media locking, lock-only or display-only startup, and restoration/deletion of settings for all three stock widget providers. Restore checks include source settings validation, completion notification to the launcher, and layout 1 when a backup is missing or unusable.
- Android 15 and Android 17 results use Robolectric. A physical Samsung handset was not instrumented.

## APK and bundle checks

```text
Original classes 1624, patched 1640, original classes preserved, APK v2 OK, verified extension calls {deliver=3, displayRequested=7, editorClosed=2, editorOpened=2, forward=10, layoutForLaunch=1, mediaLock=1, next=1, optionChanged=1, pauseLocks=1, restoreRingerMode=1, restoreStream=2, ringLock=1, sendIfPlaced=18, setFromKnob=1, showAutomaticPreference=1, start=1, startFromApp=3, startFromSystem=2, stockWidgetEvent=3, stop=1, visible=1}
Original resource names/IDs preserved: 1940 ; new: 60 Full split merge, existing resource files, original receivers/permissions and catalog verified.
Verified identical code and metadata for 727 other bundle classes.
```
