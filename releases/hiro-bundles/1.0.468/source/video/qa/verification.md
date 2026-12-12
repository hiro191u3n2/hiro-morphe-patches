# Shared-video routes on X 12.50.0-prod.01

Input base APK SHA-256 `2e983450a9336e64b93cd26c61e19daa2abe7dc25c65ec9a790cb6c61751fd70`.

The native post-detail destination is `com.x.navigation.yn` in this build. The video-tab and callback handlers use the nullable decimal parser `kotlin.text.j.A`. The patch checks both handlers and the post constructor before editing either path. It leaves both native ID null checks intact and returns a singleton post destination for a valid parsed ID. The native action, reply page and ad flag use their existing defaults. Earlier versions keep their original handlers.

`Video1250Test` passed on both routes and again after serializing and reopening the three affected classes as DEX 039. It checks the parsed ID moves, including the overlapping wide move from v0:v1 to v1:v2, with IDs 1, 4294967297, 2012345678901234567 and Long.MAX_VALUE. It also checks both null branches, constructor arguments, the singleton list, and rejection of a second application without partial mutation.

From the source directory, run the following with the built provider classes and the base bundle on the classpath. Rebuilt APKs may be passed after the original to inspect the persisted instructions.

```sh
java -m jdk.compiler/com.sun.tools.javac.Main -cp "$CLASSES:$CLI:$BASE" \
    -d "$CLASSES" video/qa/Video1250Test.java
java -Xmx480m -cp "$CLASSES:$CLI:$BASE" app.hiro.newx.video.Video1250Test "$ORIGINAL_APK" "$@"
```

Opening a link and playing a video on a device have yet to be verified.
