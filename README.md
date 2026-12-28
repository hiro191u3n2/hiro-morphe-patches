# Hiro SwiftKey Patches

Microsoft SwiftKey Beta 9.13.16.4 専用の独立ソースです。日本語予測とSamsung絵文字、解析停止、ロックフリーMessageQueueの3項目を収録しています。
「設定」→「入力」の予測AI欄とスペースキーのドットで動作状態が分かります。緑は通常、水色は64 MiB級、黄は32 MiB級、オレンジは16 MiB級、赤は停止、灰色は読み込み中です。「色の見方」で各段階の説明を確認できます。

## [v2.0.27](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.27)

Microsoft SwiftKey Beta 9.13.16.4向け。LINEの長文で変換中の文字だけが一時的に欠けたとき、同じ入力欄の前後の文を照合して読み直します。英数字を貼り付けた直後や末尾を削除した後の日本語入力で、直前の語が上書きされる問題を修正しました。
使用回数の読み込みや保存が一時的に失敗した場合に再試行し、画面点灯や省電力解除の通知が届かなかった場合は入力再開時に状態を確認します。辞書や補助AIのキャッシュを保存できない場合の再読み込みも減らしました。
Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に「日本語入力・予測変換を改善しSamsung絵文字に統一」と使用中の項目を再適用してください。実機での動作は未確認です。

[Morphe Manager 用の専用ソース](https://raw.githubusercontent.com/hiro191u3n2/hiro-morphe-patches/swiftkey-stable/patches-bundle.json)

[Hiro_SwiftKey_Patches_v2.0.27.mpp](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-swiftkey-v2.0.27/Hiro_SwiftKey_Patches_v2.0.27.mpp)
