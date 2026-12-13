# Hiro 1.0.502 · TikTok 48.1.3

グローバル版（com.zhiliaoapp.musically）の「フィード左下の文字・再投稿欄を非表示」を削除しました。選択肢は9項目、推奨設定は従来の8項目です。以前この項目を選択した場合は、元の48.1.3のAPKから作り直してください。

投稿者名や説明文を含む左下の情報欄をまとめて消す処理はありません。「フィード下部のCapCut・エフェクト誘導枠を完全遮断」は従来どおり独立した再投稿欄も隠します。スクロール時のちらつき対策とフォロー中のストーリーズ件数の制御は維持しています。ほかのソースの表示設定は変更しません。

## Build

Use JDK 21, Python 3, Bash, unzip and the tool JARs listed in the [1.0.495 build instructions](../../1.0.495/source/README.md). Set JAVA_HOME and TOOLS and run from this directory.

    bash build.sh Hiro_Morphe_Patches_v1.0.501.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.502.mpp 1.0.502 2026-12-13T17:10:54

Two builds and a delta reconstruction matched at 50,138,489 bytes with SHA-256 5b109d967e82a69a5b2065506d76837b4787b7fd5ca426d31f6eaad6fe5bfb90. The catalog check requires exactly the previous set minus the name in removed.txt. The DEX merge verifies 790 other provider classes. All 67 extension entries are byte-identical to 1.0.501.

## Verification

Set CLI to Morphe Desktop 2.7.0 with Patcher 2.9.0. The combined APK uses the nine Hiro choices with TikTok 0.11.0 including Settings, Feed tab navigation and both progress bar options.

    java -Xmx190m -cp "$CLI" qa/CheckFeed.java --original original.apk
    java -Xmx190m -cp "$CLI" qa/CheckFeed.java rebuilt.apk
    MPP=Hiro_Morphe_Patches_v1.0.502.mpp
    javac -proc:none -cp "$MPP:$CLI" -d checks qa/CheckOptions.java
    java -cp "checks:$MPP:$CLI" app.hiro.tiktok4813.manifest.CheckOptions rebuilt.apk

CheckFeed verifies the original four container accesses and absence of the Hiro hide call on the left information view. It also checks the four promotion paths, the independent repost predicate and the two story paths. See the [combined APK checks](../qa/combined-156.json) and the [Back integration test](../../1.0.498/source/qa/). No physical device testing was performed.

Manager matches the global TikTok package through the musically scope. Users of this package may also receive a badge for unchanged selections. The separate regional TikTok package with the same display name is excluded.
