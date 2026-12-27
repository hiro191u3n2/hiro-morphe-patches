# Hiro SwiftKey Patches

Microsoft SwiftKey Beta 9.13.16.4 専用の独立ソースです。日本語予測とSamsung絵文字、解析停止、ロックフリーMessageQueueの3項目を収録しています。
「設定」→「入力」の予測AI欄とスペースキーのドットで動作状態が分かります。緑は通常、水色は64 MiB級、黄は32 MiB級、オレンジは16 MiB級、赤は停止、灰色は読み込み中です。「色の見方」で各段階の説明を確認できます。

## [v2.0.5](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.5)

Microsoft SwiftKey Beta 9.13.16.4 向け。ローマ字の文字抜け・連打・隣のキーの誤入力を補い、助詞でつながる短文でも漢字交じりの候補を選びやすくしました。元の入力と自動確定の扱いは維持します。緑の通常モードでは、単位付きの数字、数量の増減、時間、方角や反対の意味を判定する処理を改善しました。候補の比較で使う作業領域を再利用し、重複する計算を減らしました。

Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。「日本語入力・予測変換を改善しSamsung絵文字に統一」を選び、同じ項目が入った旧総合版との重複選択は避けてください。Galaxy実機では未確認です。

[Morphe Manager 用の専用ソース](https://raw.githubusercontent.com/hiro191u3n2/hiro-morphe-patches/swiftkey-stable/patches-bundle.json)

[Hiro_SwiftKey_Patches_v2.0.5.mpp](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-swiftkey-v2.0.5/Hiro_SwiftKey_Patches_v2.0.5.mpp)
