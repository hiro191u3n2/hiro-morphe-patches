# [1.0.427](https://hiro-morphe-patches.otoha10.chatgpt.site) (2026-12-03)

Berry Browser 3.84.27でBFCache復帰補正が「候補数 0」で停止する問題を修正しました。新しい読み込み状態（LOADING／FINISHED）に対応し、ページ開始時のWebViewとURLを保持します。Instagramリンクのパッチも同版のリンク判定に対応しました。

* `Instagramの投稿リンクをアプリで開く` を更新しました。
* `バックフォワードキャッシュの復帰処理を補正` を更新しました。
