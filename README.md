# Hiro SwiftKey Patches

Microsoft SwiftKey Beta 9.13.16.4 専用の独立ソースです。日本語予測とSamsung絵文字、解析停止、ロックフリーMessageQueueの3項目を収録しています。
「設定」→「入力」の予測AI欄とスペースキーのドットで動作状態が分かります。緑は通常、水色は64 MiB級、黄は32 MiB級、オレンジは16 MiB級、赤は停止、灰色は読み込み中です。「色の見方」で各段階の説明を確認できます。

Microsoft SwiftKey Beta 9.13.16.4 向け。64 MiB級の予測で、入力の変化に合わせて計算を再利用し、迷う候補だけ前後の文を広げて比較します。候補の語尾やすでに有力な先頭候補を保護します。アプリごとに明示的な候補選択を一時学習し、追加の学習データはプロセス終了時に消えます。パスワード欄や学習禁止の入力欄は対象外です。

Morphe Managerでこの単独版を選び、未加工の9.13.16.4に「日本語入力・予測変換を改善しSamsung絵文字に統一」を再適用してください。同じ項目が入った旧総合版との重複選択は避けてください。Galaxy実機では未確認です。

[Morphe Manager 用の専用ソース](https://raw.githubusercontent.com/hiro191u3n2/hiro-morphe-patches/swiftkey-stable/patches-bundle.json)

[Hiro_SwiftKey_Patches_v2.0.1.mpp](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-swiftkey-v2.0.1/Hiro_SwiftKey_Patches_v2.0.1.mpp)
