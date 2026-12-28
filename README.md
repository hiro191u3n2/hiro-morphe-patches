# Hiro SwiftKey Patches

Microsoft SwiftKey Beta 9.13.16.4 専用の独立ソースです。日本語予測とSamsung絵文字、解析停止、ロックフリーMessageQueueの3項目を収録しています。
「設定」→「入力」の予測AI欄とスペースキーのドットで動作状態が分かります。緑は通常、水色は64 MiB級、黄は32 MiB級、オレンジは16 MiB級、赤は停止、灰色は読み込み中です。「色の見方」で各段階の説明を確認できます。

## [v2.0.11](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.11)

Microsoft SwiftKey Beta 9.13.16.4 向け。緑の通常モードで、1文字抜けや隣のキーの打ち間違いから熟語を探す範囲を広げました。連打による余分な「っ」や文末の誤りを補い、「雲が厚い」「父に会う」のような同音語を前後の言葉から選びます。変換候補の順番を見直し、時刻や人数を表す数字、丁寧な語尾を優先します。入力原文と自動確定用の候補は維持します。
補助モデルを使う開発環境で検証しました。端末や文章によって結果は変わります。Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。

「日本語入力・予測変換を改善しSamsung絵文字に統一」を選び、同じ項目が入った旧総合版との重複選択は避けてください。

[Morphe Manager 用の専用ソース](https://raw.githubusercontent.com/hiro191u3n2/hiro-morphe-patches/swiftkey-stable/patches-bundle.json)

[Hiro_SwiftKey_Patches_v2.0.11.mpp](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-swiftkey-v2.0.11/Hiro_SwiftKey_Patches_v2.0.11.mpp)
