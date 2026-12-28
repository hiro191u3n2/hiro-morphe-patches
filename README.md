# Hiro SwiftKey Patches

Microsoft SwiftKey Beta 9.13.16.4 専用の独立ソースです。日本語予測とSamsung絵文字、解析停止、ロックフリーMessageQueueの3項目を収録しています。
「設定」→「入力」の予測AI欄とスペースキーのドットで動作状態が分かります。緑は通常、水色は64 MiB級、黄は32 MiB級、オレンジは16 MiB級、赤は停止、灰色は読み込み中です。「色の見方」で各段階の説明を確認できます。

## [v2.0.17](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.17)

Microsoft SwiftKey Beta 9.13.16.4 向け。通常モードで、文字抜け・連打・隣のキーの打ち間違いから漢字を選ぶ処理を改善しました。上位の変換候補を実際の打鍵と照合し、単語の区切りや助詞、語尾、前後のつながりを比べます。短い動詞や形容詞、同音語とその直前の名詞、「の」でつながる名詞、場所や時刻の表現、回数と階数、予定と営業時間の区別、ローマ字の大文字候補が先頭に残る場合も調整しました。
入力原文と自動確定用の候補は維持します。Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。

「日本語入力・予測変換を改善しSamsung絵文字に統一」を選び、同じ項目が入った旧総合版との重複選択は避けてください。

[Morphe Manager 用の専用ソース](https://raw.githubusercontent.com/hiro191u3n2/hiro-morphe-patches/swiftkey-stable/patches-bundle.json)

[Hiro_SwiftKey_Patches_v2.0.17.mpp](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-swiftkey-v2.0.17/Hiro_SwiftKey_Patches_v2.0.17.mpp)
