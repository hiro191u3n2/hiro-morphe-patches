# Hiro SwiftKey Patches

Microsoft SwiftKey Beta 9.13.16.4 専用の独立ソースです。日本語予測とSamsung絵文字、解析停止、ロックフリーMessageQueueの3項目を収録しています。
「設定」→「入力」の予測AI欄とスペースキーのドットで動作状態が分かります。緑は通常、水色は64 MiB級、黄は32 MiB級、オレンジは16 MiB級、赤は停止、灰色は読み込み中です。「色の見方」で各段階の説明を確認できます。

## [v2.0.14](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.14)

Microsoft SwiftKey Beta 9.13.16.4 向け。通常モードで、ローマ字の抜け・連打・隣のキーの誤入力を再評価します。文末側からの解析と一致した日本語候補を、入力の大文字表記より優先できるようにしました。写真を撮る、連絡を取るなど、前後の語に応じて同じ読みの漢字を選びます。人数・時刻・金額などは、助数詞の読みと文脈を照合します。
入力原文と自動確定用の候補を保持します。結果は入力や端末により変わります。Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。

「日本語入力・予測変換を改善しSamsung絵文字に統一」を選び、同じ項目が入った旧総合版との重複選択は避けてください。

[Morphe Manager 用の専用ソース](https://raw.githubusercontent.com/hiro191u3n2/hiro-morphe-patches/swiftkey-stable/patches-bundle.json)

[Hiro_SwiftKey_Patches_v2.0.14.mpp](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-swiftkey-v2.0.14/Hiro_SwiftKey_Patches_v2.0.14.mpp)
