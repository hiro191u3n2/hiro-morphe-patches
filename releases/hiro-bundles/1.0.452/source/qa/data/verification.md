# Municipality, forecast and configuration regression checks

The v1.0.448 design-only APK for Yahoo!天気 11.39.0 (SHA-256 `88885cf22ff4fc1101587c59c40ab0a9e82f8e314b5b4ceecc32c9474609accc`) provided the baseline. Seven new scenarios failed under both Android 16 and Android 17 before the corrections.

| Case | Observed with v1.0.448 | Expected result |
| --- | --- | --- |
| Two current-location cards and fixed locations sharing a municipality name | The older current card could show the newly selected city's sunset immediately after another widget cached it. | A current card with mismatched identity withholds weather. Fixed cards keep their own data and the current card can display the sunset once its state commits the matching JIS code. |
| Restart or upgrade with a partially recorded current location | A city name could authorize a different location's cache. A committed JIS without any prior alias could miss a same-JIS fixed cache. | Reuse a valid committed JIS. A legacy widget with an empty JIS waits for its next resolved update. |
| Delayed forecast containing rows with different publication times | A newly revised day in a delayed reply could allow an older row to restore a previously omitted sunset. | Compare each newly seen date's own publication time with the previous snapshot. |
| Switching both location and primary metric during a fetch | A request for the old temperature card could apply its location and measurements to the reconfigured widget. | Discard the superseded transaction. Unchanged non-temperature requests retain stock behavior. |
| Delayed successful hourly forecast | A 90-minute-old forecast could overwrite a 70-minute-old one, since both were older than the error fallback window. | Order successful forecasts by publication time. An actual failed fetch retains the prior 60-minute fallback limit. |
| A forecast reporting a publication time in the future | A missing value with the bad timestamp could hide the current sunset and lock out later valid responses. | Reject unpublished revisions in Japan time, suppress legacy rows already in that state and accept the next valid response. |
| A single forecast issue contains both a sunset and a duplicate missing row | Whichever row arrived last won, so a missing duplicate could erase the only valid time. | Keep the known time within that publication, including repeated worker responses. A newer publication can still explicitly remove it. |

## Final artifacts

| Artifact | SHA-256 |
| --- | --- |
| Aggregate MPP | `30d45578f0344a765c8c12d591a8c8274c4a9fa4a819242f9bb6fb2e95b20473` |
| Signed APK with the design selection alone | `73be4849c462e9facdd7bc41402b3b625c562e9ea598748c1f7c65573536dcd1` |
| Signed APK with all five Yahoo weather selections | `a14b610ed6b196ea95541e8c9ee7e28043c296d7e211b7bbe029c348c87c0d96` |

The signed design-only build passed all 44 platform executions, 22 per Android version. These comprise 14 new race/invalid data checks, 2 persisted future-issue checks, 10 sunset compatibility checks, 4 existing row-ordering checks and 14 existing observation transaction checks. The all-five build separately passed the same 14 new checks. Both signed DEX files passed data-path and render-clock verification; the stock transaction comparison retained all 204 original instructions and their branch destinations.

The platform checks run production Java with the signed application's resources and the Android framework through Robolectric. The forecast, observation and widget-state classes at the boundary are compile-only ABI fixtures. A separate DEX check follows the signed app's live worker through its saved widget state, stock data requests, transaction and rendering bridge. Simultaneous widget completion is tested using controlled, reproducible completion orderings. No physical phone or live weather backend is involved.

To reproduce the platform checks, point `PLATFORM_RUNNER`, `RUNTIME_SOURCE_DIR`, `YAHOO_LINKAGE`, `WEATHER_APK` and the Android/Robolectric environment at the desired build as described by the release's platform runner. Use `run-races.sh` for the seven old-to-new comparisons and `run-detail.sh` for sunset compatibility and persisted future-issue recovery. The compatibility suite updates two historical expected results to require committed JIS after an upgrade. For the standalone and combined signed DEX checks, compile the shared `Scan.java` and use `SCAN_CP=classes:morphe.jar python3 verify-data-path.py path/to/patched.apk`.
