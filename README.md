# Hiro SwiftKey Patches

Microsoft SwiftKey Beta 9.13.16.4 専用の独立ソースです。日本語予測とSamsung絵文字、解析停止、ロックフリーMessageQueueの3項目を収録しています。
「設定」→「入力」の予測AI欄とスペースキーのドットで動作状態が分かります。緑は通常、水色は64 MiB級、黄は32 MiB級、オレンジは16 MiB級、赤は停止、灰色は読み込み中です。「色の見方」で各段階の説明を確認できます。

## [v2.0.22](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.22)

Microsoft SwiftKey Beta 9.13.16.4 向け。日本語辞書を必要な部分から読み込めるようにし、索引と文脈ルールを圧縮しました。連続入力時の辞書検索を再利用し、入力が進んだ後の古い予測処理を打ち切ります。消灯時やキーボードを閉じたときは先読みを止め、再表示時に再開します。辞書の語数、表示候補数、自動確定のルールは維持しています。
Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。

「日本語入力・予測変換を改善しSamsung絵文字に統一」を選び、同じ項目が入った旧総合版との重複選択は避けてください。

[Morphe Manager 用の専用ソース](https://raw.githubusercontent.com/hiro191u3n2/hiro-morphe-patches/swiftkey-stable/patches-bundle.json)

[Hiro_SwiftKey_Patches_v2.0.22.mpp](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-swiftkey-v2.0.22/Hiro_SwiftKey_Patches_v2.0.22.mpp)
