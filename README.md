# Hiro SwiftKey Patches

Microsoft SwiftKey Beta 9.13.16.4 専用の独立ソースです。日本語予測とSamsung絵文字、解析停止、ロックフリーMessageQueueの3項目を収録しています。
「設定」→「入力」の予測AI欄とスペースキーのドットで動作状態が分かります。緑は通常、水色は64 MiB級、黄は32 MiB級、オレンジは16 MiB級、赤は停止、灰色は読み込み中です。「色の見方」で各段階の説明を確認できます。

## [v2.0.28](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.28)

Microsoft SwiftKey Beta 9.13.16.4向け。通常モードで、回数の「回」と建物の「階」を前後の言葉から判別し、誤入力時の候補を改善しました。短文やローマ字が1文字抜けた入力では、名詞と助詞、動詞のつながりを見て漢字候補を選びます。
次の単語は直前の文脈と目的語を照合し、意味の合う候補を優先します。入力原文を残し、自動確定の候補は変更しません。
Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に「日本語入力・予測変換を改善しSamsung絵文字に統一」と使用中の項目を再適用してください。実機での動作は未確認です。

[Morphe Manager 用の専用ソース](https://raw.githubusercontent.com/hiro191u3n2/hiro-morphe-patches/swiftkey-stable/patches-bundle.json)

[Hiro_SwiftKey_Patches_v2.0.28.mpp](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-swiftkey-v2.0.28/Hiro_SwiftKey_Patches_v2.0.28.mpp)
