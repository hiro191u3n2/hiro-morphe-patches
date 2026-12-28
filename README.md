# Hiro SwiftKey Patches

Microsoft SwiftKey Beta 9.13.16.4 専用の独立ソースです。日本語予測とSamsung絵文字、解析停止、ロックフリーMessageQueueの3項目を収録しています。
「設定」→「入力」の予測AI欄とスペースキーのドットで動作状態が分かります。緑は通常、水色は64 MiB級、黄は32 MiB級、オレンジは16 MiB級、赤は停止、灰色は読み込み中です。「色の見方」で各段階の説明を確認できます。

## [v2.0.13](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.13)

Microsoft SwiftKey Beta 9.13.16.4 向け。緑の通常モードで、誤入力の位置が曖昧なときに文末からも読みを探索します。端末内の小型モデルが候補を比較し、数量・時刻・金額・助数詞や、同音異義語と漢字かな表記の選択を改善します。手動で繰り返し選び直した変換は同じアプリと読みで優先します。追加の学習はキーボードのプロセス内でのみ有効です。
入力原文と自動確定用の候補は維持します。開発環境での検証で、端末や文章により結果は変わります。Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。

「日本語入力・予測変換を改善しSamsung絵文字に統一」を選び、同じ項目が入った旧総合版との重複選択は避けてください。

[Morphe Manager 用の専用ソース](https://raw.githubusercontent.com/hiro191u3n2/hiro-morphe-patches/swiftkey-stable/patches-bundle.json)

[Hiro_SwiftKey_Patches_v2.0.13.mpp](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-swiftkey-v2.0.13/Hiro_SwiftKey_Patches_v2.0.13.mpp)
