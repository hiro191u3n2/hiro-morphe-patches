# Hiro SwiftKey Patches

Microsoft SwiftKey Beta 9.13.16.4 専用の独立ソースです。日本語予測とSamsung絵文字、解析停止、ロックフリーMessageQueueの3項目を収録しています。
「設定」→「入力」の予測AI欄とスペースキーのドットで動作状態が分かります。緑は通常、水色は64 MiB級、黄は32 MiB級、オレンジは16 MiB級、赤は停止、灰色は読み込み中です。「色の見方」で各段階の説明を確認できます。

Microsoft SwiftKey Beta 9.13.16.4 向け。緑の通常モードで、同じ入力の計算を再利用し、判断の難しい候補を前後の文と補助モデルで再評価します。次の単語の予測では数量や時間、増減の向きも考慮します。文字モデルの重みは圧縮したまま保持し、必要な分だけ計算時に展開します。

Morphe Managerでこの単独版を選び、未加工の9.13.16.4に「日本語入力・予測変換を改善しSamsung絵文字に統一」を再適用してください。同じ項目が入った旧総合版との重複選択は避けてください。Galaxy実機では未確認です。

[Morphe Manager 用の専用ソース](https://raw.githubusercontent.com/hiro191u3n2/hiro-morphe-patches/swiftkey-stable/patches-bundle.json)

[Hiro_SwiftKey_Patches_v2.0.2.mpp](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-swiftkey-v2.0.2/Hiro_SwiftKey_Patches_v2.0.2.mpp)
