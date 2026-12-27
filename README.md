# Hiro SwiftKey Patches

Microsoft SwiftKey Beta 9.13.16.4 専用の独立ソースです。日本語予測とSamsung絵文字、解析停止、ロックフリーMessageQueueの3項目を収録しています。
「設定」→「入力」の予測AI欄とスペースキーのドットで動作状態が分かります。緑は通常、水色は64 MiB級、黄は32 MiB級、オレンジは16 MiB級、赤は停止、灰色は読み込み中です。「色の見方」で各段階の説明を確認できます。

## [v2.0.7](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.7)

Microsoft SwiftKey Beta 9.13.16.4 向け。緑の通常モードで、文字のつながりと活用形を使って、ローマ字の1文字抜け、連打、隣のキーの打ち間違い、短文の漢字変換の候補を改善しました。入力した原文と自動確定に使う候補は維持します。
開発時に使用した日本語の文例から文字のつながりを集計しています。新しい文や実機で同じ正解率を保証するものではありません。Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。

「日本語入力・予測変換を改善しSamsung絵文字に統一」を選び、同じ項目が入った旧総合版との重複選択は避けてください。

[Morphe Manager 用の専用ソース](https://raw.githubusercontent.com/hiro191u3n2/hiro-morphe-patches/swiftkey-stable/patches-bundle.json)

[Hiro_SwiftKey_Patches_v2.0.7.mpp](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-swiftkey-v2.0.7/Hiro_SwiftKey_Patches_v2.0.7.mpp)
