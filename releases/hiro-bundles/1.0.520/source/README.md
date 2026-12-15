# TikTok 48.1.3 comment panel layout

The collapsed input row can finish above the usable bottom of a vertical comment page on first open. The 48.1.3 layouts contain a separate pager, a list column, and an input slot. A fixed pager can leave unused space. The built-in panel gap callback can also change bottom padding and margin together. A screenshot does not identify which path ran on the phone.

This optional, default-enabled patch binds to CommentPanelFakeInput after its base view initialization. On API 30+ the listener checks geometry after layout and once more after delayed adjustments. It consumes only large gaps explained by the pager or column bounds. It preserves the sheet header, existing controls, any overhang and safe navigation space. It leaves editing, management mode, landscape and unknown layouts alone. No feed hook or keyboard setting is changed.

Use the regular Hiro source and reapply the selection to an unmodified global TikTok 48.1.3 APK. The setting can be deselected in Manager and the original APK patched again independently of the other Hiro items.

## Reproduction

From this source directory run the following commands with JDK tools, Python 3 and the three build dependencies recorded in qa/results.json. The Robolectric test classpath expects compile/android-all.jar, libs containing Robolectric 4.18.1 and JUnit 4.13.2 with dependencies, and sdk with the offline API 37 runtime.

```sh
bash build.sh "$BASE_519" "$TOOLS" "$OUT" 1.0.520 2026-12-15T06:24:18
(cd qa && bash run.sh "$ROBOLECTRIC_HOME")
```

The release workflow uses the binary delta and checks the result against the release digest. The regular update descriptor is at the root of the main and dev branches. The entry for the musically package scopes the change to TikTok. The Manager checks exercise its selection logic. Device display and on-device update indicators require phone confirmation.
