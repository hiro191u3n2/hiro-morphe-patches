# Count formatting on X 12.48.1-prod.01

`Count1248Test.java` loads the original APK and checks the shared count formatter plus seven independent paths. Each method must match its recorded instruction fingerprint before a change is made.

The shared formatter preserves the original locale-aware `NumberFormat.format(long)` branch. All independent formatters preserve their native path when the saved option is off. The notification and camera hooks resume the original rendering after obtaining the unabridged text. The stock-card hook preserves sign, currency and decimal formatting while bypassing unit scaling.

The test checks all eight targets, the actual branch destinations and rejection of previously changed methods. It passed against original base APK SHA-256 `86f803d5ce3eb0f686cc476fd17c32472b9df68d6ef324ae3d2d0976e7a257e1`.

The extension and combined-settings preference bridge are reused from the released bundle. Device rendering requires a device check.

```sh
java -m jdk.compiler/com.sun.tools.javac.Main \
  -cp "$CLASSES:$TOOLS/morphe.jar:$TOOLS/aggregate.jar" \
  -d "$CLASSES" count/qa/Count1248Test.java
java -Xmx1100m -cp "$CLASSES:$TOOLS/morphe.jar:$TOOLS/aggregate.jar" \
  app.hiro.newxui.patches.Count1248Test "$ORIGINAL_APK"
```
