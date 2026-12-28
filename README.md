# Hiro SwiftKey Patches

Microsoft SwiftKey Beta 9.13.16.4 専用の独立ソースです。日本語予測とSamsung絵文字、解析停止、ロックフリーMessageQueueの3項目を収録しています。
「設定」→「入力」の予測AI欄とスペースキーのドットで動作状態が分かります。緑は通常、水色は64 MiB級、黄は32 MiB級、オレンジは16 MiB級、赤は停止、灰色は読み込み中です。「色の見方」で各段階の説明を確認できます。

## [v2.0.24](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.24)

Microsoft SwiftKey Beta 9.13.16.4 向け。LINEの文中で変換中の文字だけが一時的に欠ける場合に入力欄を再確認します。実際の削除や別の入力欄への切り替えは維持します。連続入力で遅れた処理が新しい候補を消す問題と、読みの変更時の先読み中断漏れを修正しました。非圧縮辞書はキャッシュに書き込めない場合も少ないメモリで読み込みます。辞書と補助AIの展開中断後に残る一時ファイルと、画面消灯通知の登録失敗からの復帰にも対応しました。 選択した語句を括弧で囲む際、閉じ括弧の挿入が続けて拒否されても、同じ範囲を選び直したときに開き括弧が重ならないようにしました。
候補の並びは使用回数に加え、固定指定・直前に選んだ変換・文脈も反映します。今回の修正で自動確定の順序は変えていません。
Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。

「日本語入力・予測変換を改善しSamsung絵文字に統一」を選び、同じ項目が入った旧総合版との重複選択は避けてください。

[Morphe Manager 用の専用ソース](https://raw.githubusercontent.com/hiro191u3n2/hiro-morphe-patches/swiftkey-stable/patches-bundle.json)

[Hiro_SwiftKey_Patches_v2.0.24.mpp](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-swiftkey-v2.0.24/Hiro_SwiftKey_Patches_v2.0.24.mpp)
