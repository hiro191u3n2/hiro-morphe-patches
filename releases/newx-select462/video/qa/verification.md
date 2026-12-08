# Shared-video routes on X 12.48.1-prod.01

`Video1248Test.java` loads both original shared-video handlers and the native `FromId` destination constructor from the original APK. Both handlers and the constructor must match recorded instruction fingerprints.

The patch redirects a parsed post ID through `com.x.navigation.dn`. It keeps the ID as a 64-bit integer, applies the native default action and display flags, and returns the singleton destination before the immersive-video route. Existing path parsing remains in the original handlers.

The test passed for both routes and post IDs 1, 4294967297, 2012345678901234567 and `Long.MAX_VALUE`. It checks the inserted instructions, constructor operands, default mask and changed-method fingerprint. The original base APK SHA-256 is `86f803d5ce3eb0f686cc476fd17c32472b9df68d6ef324ae3d2d0976e7a257e1`.

Actual link opening and video playback require a device check.

```sh
java -m jdk.compiler/com.sun.tools.javac.Main \
  -cp "$CLASSES:$TOOLS/morphe.jar:$TOOLS/aggregate.jar" \
  -d "$CLASSES" video/qa/Video1248Test.java
java -Xmx1100m -cp "$CLASSES:$TOOLS/morphe.jar:$TOOLS/aggregate.jar" \
  app.hiro.newx.video.Video1248Test "$ORIGINAL_APK"
```
