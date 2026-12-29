# Hiro SwiftKey Patches

Microsoft SwiftKey Beta 9.13.16.4 専用の独立ソースです。日本語予測とSamsung絵文字、解析停止、ロックフリーMessageQueueの3項目を収録しています。
「設定」→「入力」の予測AI欄とスペースキーのドットで動作状態が分かります。緑は通常、水色は64 MiB級、黄は32 MiB級、オレンジは16 MiB級、赤は停止、灰色は読み込み中です。「色の見方」で各段階の説明を確認できます。

## [v2.0.29](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.29)

Microsoft SwiftKey Beta 9.13.16.4向け。回数の「回」と「階」の区別や、ローマ字の1文字抜けの補正に加え、短文で助詞と前後の言葉を照合し、英字や人名が先に出る場合の変換を改善しました。
通常モードの先読みでは、移動先や直前の動作を使って、上り下りや開閉など反対の意味を持つ候補を区別します。
Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に「日本語入力・予測変換を改善しSamsung絵文字に統一」と使用中の項目を再適用してください。実機での動作は未確認です。

[Morphe Manager 用の専用ソース](https://raw.githubusercontent.com/hiro191u3n2/hiro-morphe-patches/swiftkey-stable/patches-bundle.json)

[Hiro_SwiftKey_Patches_v2.0.29.mpp](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-swiftkey-v2.0.29/Hiro_SwiftKey_Patches_v2.0.29.mpp)
