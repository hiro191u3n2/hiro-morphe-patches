# Volume Ace 3.8.4 (118) widget update

The verified Hiro Morphe Patches v1.0.450 archive is 49,422,240 bytes. Its SHA-256 is `55b684fc7bbb2335bbce850772f093b7a279c47e969423f76d03da4847182fcc`. The base is the published v1.0.449, SHA-256 `30d45578f0344a765c8c12d591a8c8274c4a9fa4a819242f9bb6fb2e95b20473`.

The Morphe patcher applied the selected patch to the original Volume Ace 3.8.4 (118) split APK set. The APK was rebuilt and signed for verification. Inspection confirmed all 1,624 original host classes and 1,940 existing resource IDs. The manifest permission set is unchanged and has no INTERNET permission. Comparing canonical DEX representations of the aggregate bundle shows unchanged definitions for all 727 unrelated patch provider classes. The JVM patch catalog matches the embedded Android selection names.

The Manager history was checked against the public stable and development formats for 22 packages, 60 installed versions, and 14,640 update decisions. Tests for renamed and cloned packages account for 108 additional cases. The selected existing Volume Ace option receives the update indicator.

The Android 15 (API 35) and Android 17 (API 37) Robolectric framework runs each passed 25 of 25 runtime and rendering tests. They include delayed display power and keyguard transitions, actual rendered values after unlocking, changed-row delivery to multiple widget IDs, deferred resizing, preference changes, retry after background foreground-service restrictions, non-waking recovery alarms, temporary audio errors, black backgrounds, and volume-to-zero transitions.

The two dedicated packaged-host service regressions passed on the Android 17 (API 37) framework using the exact signed verification APK (1,980,555 bytes). All 1,636 DEX classes were translated without error. The host checks exercise service redelivery with a null intent, independent ring and media locks, and editing a profile while the service is running. On v1.0.439 the same input reproduced an unlocked ring level reverting from 4 to 2.

A physical Galaxy S26 Ultra was unavailable for long-duration testing.
