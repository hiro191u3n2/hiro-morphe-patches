# Hiro 1.0.500 · TikTok 48.1.3

グローバル版の com.zhiliaoapp.musically 48.1.3 について、Hiro 1.0.499 の全13項目を [TikTok 0.11.0](https://github.com/icysymmetra/tiktok-patches-for-morphe/releases/tag/v0.11.0) の機能と比較しました。通常の操作で同じ目的を果たし、TikTok 側で設定できる3項目を削除しました。残る10項目のうち、日本語化と左下の情報欄の非表示は初期オフです。

| Hiro の項目 | 判定 | TikTok 側での設定または残した理由 |
| --- | --- | --- |
| 動画のシークバーを常時表示 | 削除 | Show the progress bar（初期オン） |
| シーク中の動画プレビューサムネイルを表示 | 削除 | Show the progress bar thumbnail（初期オン） |
| 旧パッチ版の上書き用にバージョンコードを維持 | 削除 | Hide Play Store update offer（初期オフ）。インストール時の内部番号は同じ 2147483647 |
| 戻る1回で終了・履歴削除 | 維持 | Feed tab navigation に加え、Android の「最近使ったアプリ」からも消す |
| 共有リンクの小窓を省略して動画を直接再生 | 維持 | 外部リンクからの起動経路と直接再生を制御する |
| フィード左下の文字・再投稿欄を非表示 | 維持 | Clear display の透明度をゼロにし Hide the repost chip を併用すると見た目は近い。Hiro は再描画時も情報欄を余白ごと消す |
| フィード下部のCapCut・エフェクト誘導枠を完全遮断 | 維持 | アンカーと下部ボタンなどをまとめて対象にする |
| フォロー中のストーリーズ件数を非表示 | 維持 | ストーリーズの列を残し、フォロー中の件数表示だけを隠す |
| スクロール中の文字とアイコンの描画を安定させる | 維持 | スクロール時の描画レイヤーを調整する |
| スクロール時の左下の文字のちらつきを防ぐ | 維持 | フィード内の位置ずれを抑える |
| TikTok設定を日本語化 | 維持 | TikTok 側の Settings に日本語を追加する |
| ロックフリーMessageQueueを有効化 | 維持 | 対象 SDK を37に変更する |
| TikTok 怪しい通信だけ遮断 | 維持 | 個別の通信設定とは対象範囲が異なる |

TikTok 側のシーク関連設定が優先されます。動画の制御情報がない場合は操作できないことがあり、高負荷時にはプレビューが省略されることがあります。以前 Hiro で内部番号の維持を選択した場合は、上書き前に TikTok 側の Hide Play Store update offer を選び、同じ署名鍵を使ってください。使っていなかった場合はオフで構いません。

## Build and checks

Use JDK 21, Python 3, Bash, unzip and the three tool JARs listed in the [1.0.495 build instructions](../../1.0.495/source/README.md). Set JAVA_HOME and TOOLS and run from this directory.

    bash build.sh Hiro_Morphe_Patches_v1.0.499.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.500.mpp 1.0.500 2026-12-13T16:06:13

Two builds and the release delta reconstruction matched at 50,133,997 bytes, SHA-256 f01522c16ff12cdf51108796743aa86fca69a0d5e2910cf9b2475552451ad0a2. The build compares the catalog against the previous set minus the three rows in removed.txt, checks 789 unaffected DEX classes and removes just the seekbarType helper from the display extension.

Use the new MPP and Morphe Desktop 2.7.0 with Patcher 2.9.0. The optional APK argument checks the combined build with all ten Hiro options, including the display extension, and the TikTok progress bar and preview options. Omit the argument to check the manifest alone.

    MPP=Hiro_Morphe_Patches_v1.0.500.mpp
    javac -proc:none -cp "$MPP:$CLI" -d checks qa/CheckOptions.java
    java -cp "checks:$MPP:$CLI" app.hiro.tiktok4813.manifest.CheckOptions rebuilt.apk

The [combined build](../qa/combined-157.json) also passed the [Back integration checks](../../1.0.498/source/qa/) with Feed tab navigation. The test covered APK reconstruction and bytecode. Playback, gestures and installation on a physical device remain untested.
