# X 12.50.0-prod.01 count formatting

The original base APK has SHA-256 `2e983450a9336e64b93cd26c61e19daa2abe7dc25c65ec9a790cb6c61751fd70`. All eight class names changed since 12.48.1. The shared count formatter is now `com.google.android.play.core.appupdate.b.e0(long, Integer, boolean)`. The view-count entry point `z0` still calls it after initializing the localized formats. The new branch routes directly to the application's grouped `NumberFormat.format(long)`, retaining the original long argument.

The subscription, promotion (reach and total), sports, Spaces notification, camera and stock card sites have separate guards. Each checks the original method body and register count. The notification and camera sites continue rendering in X after obtaining the grouped string. The stock card keeps its own sign, currency and decimals.

The original APK passed the input test. A standalone Morphe Desktop 2.7.0 test using the new provider with only `件数を省略せず全桁表示` selected passed patching and rebuilding. The output passed the DEX test with all eight methods, raw inputs, branch destinations, the standalone default and both extension overloads checked. The output test also recognizes the optional Hiro display-settings bridge. Device rendering was not tested.

Run these commands from the X source directory. Set CLASSES to the compiled provider directory, CLI to the Morphe Desktop JAR, and BUNDLE to the candidate MPP.

```sh
java -m jdk.compiler/com.sun.tools.javac.Main \
  -cp "$CLASSES:$CLI:$BUNDLE" -d "$CLASSES" count/qa/Count1250Test.java
java -Xmx520m -cp "$CLASSES:$CLI:$BUNDLE" \
  app.hiro.newxui.patches.Count1250Test "$ORIGINAL_APK"
java -Xmx520m -cp "$CLASSES:$CLI:$BUNDLE" \
  app.hiro.newxui.patches.Count1250Test "$OUTPUT_APK" --patched
```
