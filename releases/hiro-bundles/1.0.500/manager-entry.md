# [1.0.500](https://hiro-morphe-patches.otoha10.chatgpt.site) (2026-12-14)

TikTok 48.1.3で、TikTok 0.11.0と機能が重なるシークバー、プレビュー画像、上書き用の内部番号の3項目をHiroから削除しました。Hiroは10項目（推奨8項目）です。

TikTok側の「Show the progress bar」「Show the progress bar thumbnail」は初期オンです。動画情報の欠落時や高負荷時の表示はTikTok側の動作に従います。以前Hiroのバージョンコード維持をオンにしていた場合は、上書き前にTikTok側の「Hide Play Store update offer」をオンにし、同じ署名鍵を使ってください。使っていなかった場合はオフのままで構いません。

* **musically - TikTok:** 「シーク中の動画プレビューサムネイルを表示（TikTok 48.1.3）」を削除しました。
* **musically - TikTok:** 「動画のシークバーを常時表示（TikTok 48.1.3）」を削除しました。
* **musically - TikTok:** 「旧パッチ版の上書き用にバージョンコードを維持（TikTok 48.1.3）」を削除しました。
