# X 12.46.1 Back compatibility

The 1.0.407 provider checked all of MainActivity.onCreate against stock bytecode. Piko can legitimately insert its TimelineRefreshGate.markPostDeepLink hook in this method. Those instructions changed the fingerprint and caused the original patch to abort.

The updated provider locates the unique parent onCreate(Bundle) invocation in the concrete X lifecycle method. It reuses that call's actual activity register, inserts the same runtime hook immediately afterward, and checks for an existing installation. The root-navigation runtime and the earlier X version's patch path are unchanged.

The comparison in qa/BackCompositionTest.java checks the single added call against a Piko-only control APK. qa.json records the selected patches, the original failure, the successful 55-patch build and the standalone Back build. The Manager parser counts the NewX patch-name prefix as an app-name mention. The release declares one changed patch and records the other X selections that this alias also matches.
