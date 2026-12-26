# [1.0.587](https://hiro-morphe-patches.otoha10.chatgpt.site) (2026-12-27)

Microsoft SwiftKey Beta の3項目とAIモデルを単独版へ移し、総合版のサイズを約545 MBから約5.7 MBに削減しました。他のアプリの選択項目は維持しています。
SwiftKeyにパッチを適用する場合は、Morphe Managerで以下の専用ソースを追加してください。
https://raw.githubusercontent.com/hiro191u3n2/hiro-morphe-patches/swiftkey-stable/patches-bundle.json

* `テレメトリ・解析・エラー報告を停止` を削除しました。
* `ロックフリーMessageQueueを有効化（SwiftKey Beta）` を削除しました。
* `日本語入力・予測変換を改善しSamsung絵文字に統一` を削除しました。
