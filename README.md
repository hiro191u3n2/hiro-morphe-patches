# Hiro SwiftKey Patches

Microsoft SwiftKey Beta 9.13.16.4 専用の独立ソースです。日本語予測とSamsung絵文字、解析停止、ロックフリーMessageQueueの3項目を収録しています。
「設定」→「入力」の予測AI欄とスペースキーのドットで動作状態が分かります。緑は通常、水色は64 MiB級、黄は32 MiB級、オレンジは16 MiB級、赤は停止、灰色は読み込み中です。「色の見方」で各段階の説明を確認できます。

## [v2.0.12](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.12)

Microsoft SwiftKey Beta 9.13.16.4 向け。緑の通常モードで日本語の読みと判断できる場合に、ローマ字の大文字候補よりも漢字を含む変換候補を優先します。入力原文、大文字候補、自動確定用の候補は保持します。1文字抜け、連打、隣のキーの誤入力に対する熟語の探索を広げ、変換候補の異なる部分と前後のつながりを比べます。動物の数、時刻、駅の番線、部屋の広さなどの変換も調整しました。
補助モデルを使う開発環境で検証しました。端末や文章によって結果は変わります。Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。

「日本語入力・予測変換を改善しSamsung絵文字に統一」を選び、同じ項目が入った旧総合版との重複選択は避けてください。

[Morphe Manager 用の専用ソース](https://raw.githubusercontent.com/hiro191u3n2/hiro-morphe-patches/swiftkey-stable/patches-bundle.json)

[Hiro_SwiftKey_Patches_v2.0.12.mpp](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-swiftkey-v2.0.12/Hiro_SwiftKey_Patches_v2.0.12.mpp)
