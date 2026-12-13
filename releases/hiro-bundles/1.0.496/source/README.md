# Hiro 1.0.496 · TikTok 48.1.3

The global app com.zhiliaoapp.musically has thirteen named selections, all for 48.1.3. The ten defaults and three opt-ins keep their 1.0.495 names. Settings translation requires Metra Settings. The maximum version code remains opt-in.

## Rebuild

Use the JDK 21 and tool versions and checksums listed in the 1.0.495 release source README. In this source directory run

    bash build.sh Hiro_Morphe_Patches_v1.0.495.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.496.mpp 1.0.496 2026-12-13T12:51:43

Two independent builds and a reconstruction from delta.zst produced the same 50,119,849 bytes. SHA-256 is ee4745893d2ca6ee8c648dc81c1f30bd77618b2606230c2d0b6c99676413fced.

The JVM and Android providers drop 52 dedicated classes, and three unused extensions are removed. MediaQueuePatch drops its old TikTok field. LegacySelection omits the former global OneBack registration while keeping the shared implementation, including the separate trill app. The runtime hiro_tiktok4753.mpe still supplies the tested 48.1.3 feed hooks. The normalized DEX comparison covers all 802 unaffected classes. The packaging check compares all unchanged ZIP payloads and both catalogues.

## Selection and build checks

The old and new scroll selections together reproduced the 47.4.3 error at ScrollLayersPatch.java line 131 in 1.0.495. SingleTikTokVersion rejects that release and accepts 1.0.496. The release workflow checks that global TikTok registrations never mix version targets. When moving to a newer app release, remove the previous selections and check saved names including unversioned entries.

For the Manager 2.12.0-dev.1 check, run qa/check_saved.py with that release's PatchSelectionExtensions.kt as argument. Compile the resulting Saved.kt using kotlinc -include-runtime and run the jar with the releases/hiro-bundles directory as argument. The extracted validation function passed 32,937 combinations including a separate Settings source. All old names are discarded on validation. A previous old-only selection may need Recommended patches.

Morphe Desktop 2.7.0 rebuilt the original global 48.1.3 APK (2024801030) with validation enabled. Both the ten defaults and all thirteen with seven Metra 0.11.0 selections succeeded. The QA summaries include DEX checksums, class coverage, native path coverage, the pager flag and scroll mask, a single positioning hook and the compatible bottom bar when present. These unsigned builds do not establish installation, playback or phone rendering.

Manager's parser also treats some quoted patch names as app labels. The obsolete Back choice is shared by several apps. The affected lines are scoped to the musically package segment to avoid marking the other TikTok app, Instagram and Trip.com. The fourteen documented scope matches include the thirteen current-only choices and the empty selection on the global app. They can show an update even when no retired item was selected.
