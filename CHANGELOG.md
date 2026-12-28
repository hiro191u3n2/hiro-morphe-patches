# [2.0.11](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.11) (2026-12-28)

Microsoft SwiftKey Beta 9.13.16.4 向け。緑の通常モードで、1文字抜けや隣のキーの打ち間違いから熟語を探す範囲を広げました。連打による余分な「っ」や文末の誤りを補い、「雲が厚い」「父に会う」のような同音語を前後の言葉から選びます。変換候補の順番を見直し、時刻や人数を表す数字、丁寧な語尾を優先します。入力原文と自動確定用の候補は維持します。
補助モデルを使う開発環境で検証しました。端末や文章によって結果は変わります。Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。

* `日本語入力・予測変換を改善しSamsung絵文字に統一` を更新しました。

# [2.0.10](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.10) (2026-12-28)

Microsoft SwiftKey Beta 9.13.16.4 向け。緑の通常モードで、時刻・金額・人数・回数などの読みを前後の言葉と照合します。1文字抜け、連打、隣のキーの打ち間違いで候補に出にくかった熟語を補い、「予定を空ける」のような同音語の変換も改善しました。入力原文と自動確定用の候補は維持します。
補助モデルを使う開発環境で検証しました。端末や文章によって結果は変わります。Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。

* `日本語入力・予測変換を改善しSamsung絵文字に統一` を更新しました。

# [2.0.9](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.9) (2026-12-28)

Microsoft SwiftKey Beta 9.13.16.4 向け。緑の通常モードで、1文字抜けや連打、隣のキーの打ち間違い、短文の漢字変換の候補順を調整しました。ローマ字の並びと、補った文字の前後で助詞や動詞が自然につながるかを照合します。入力した原文と自動確定に使う候補は維持します。
補助モデルを使う開発環境で検証しました。文章や端末によって結果は変わります。Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。

* `日本語入力・予測変換を改善しSamsung絵文字に統一` を更新しました。

# [2.0.8](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.8) (2026-12-27)

Microsoft SwiftKey Beta 9.13.16.4 向け。緑の通常モードで、入力どおりの読みと1文字補正した読みを比較し、辞書の表記や文法、前後の文字から変換候補を選びます。文字抜け、連打、隣のキーの打ち間違い、短文の漢字変換に対応し、同音異義語の候補も広げました。入力した原文と自動確定に使う候補は維持します。
開発用の文例で候補の順位を調整しています。文章や端末によって結果は変わります。Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。

* `日本語入力・予測変換を改善しSamsung絵文字に統一` を更新しました。

# [2.0.7](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.7) (2026-12-27)

Microsoft SwiftKey Beta 9.13.16.4 向け。緑の通常モードで、文字のつながりと活用形を使って、ローマ字の1文字抜け、連打、隣のキーの打ち間違い、短文の漢字変換の候補を改善しました。入力した原文と自動確定に使う候補は維持します。
開発時に使用した日本語の文例から文字のつながりを集計しています。新しい文や実機で同じ正解率を保証するものではありません。Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。

* `日本語入力・予測変換を改善しSamsung絵文字に統一` を更新しました。

# [2.0.6](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.6) (2026-12-27)

Microsoft SwiftKey Beta 9.13.16.4 向け。緑の通常モードで、ローマ字の文字抜け・連打・隣のキーの打ち間違いから、活用形や会話文に合う漢字候補を探す処理を改善しました。数量・時刻・日付・方向の判断を見直し、同じ入力で辞書を引き直す回数を減らしました。
Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。新しい問題で各分野97%以上の正解率は確認できていません。Galaxy実機での動作は未確認です。

* `日本語入力・予測変換を改善しSamsung絵文字に統一` を更新しました。

# [2.0.5](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.5) (2026-12-27)

Microsoft SwiftKey Beta 9.13.16.4 向け。ローマ字の文字抜け・連打・隣のキーの誤入力を補い、助詞でつながる短文でも漢字交じりの候補を選びやすくしました。元の入力と自動確定の扱いは維持します。緑の通常モードでは、単位付きの数字、数量の増減、時間、方角や反対の意味を判定する処理を改善しました。候補の比較で使う作業領域を再利用し、重複する計算を減らしました。
Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。

* `日本語入力・予測変換を改善しSamsung絵文字に統一` を更新しました。

# [2.0.4](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.4) (2026-12-27)

Microsoft SwiftKey Beta 9.13.16.4 向け。ローマ字の誤入力から、辞書と文脈に合う漢字交じりの候補を上位に出しやすくしました。元の入力と自動確定の扱いは維持します。緑の通常モードでは、入数と組数、釣り銭、経過時間、向きに応じた左右、反対の意味を持つ表現の判断を改善しました。判定が済んだ候補での再計算を減らしました。
Morphe ManagerでSwiftKey専用ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。

* `日本語入力・予測変換を改善しSamsung絵文字に統一` を更新しました。

# [2.0.3](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.3) (2026-12-27)

Microsoft SwiftKey Beta 9.13.16.4 向け。緑の通常モードで、時刻・数量の計算や反対の意味を持つ候補の判定を改善しました。次の語の先読みには会話の流れやアプリ別の選択傾向を反映し、再計算を減らします。打ち間違いの修正候補に、辞書と文脈に合う漢字交じりの表記を追加しました。日本語QWERTYでは指の移動方向と隣のキーへのずれを学習し、打鍵調整で苦手なキーの練習と補正状況の確認ができます。
Morphe Managerで単独ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。実機での速度や補正効果は端末と使い方で変わります。

* `日本語入力・予測変換を改善しSamsung絵文字に統一` を更新しました。

# [2.0.2](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.2) (2026-12-27)

Microsoft SwiftKey Beta 9.13.16.4 向け。緑の通常モードで、同じ入力の計算を再利用し、判断の難しい候補を前後の文と補助モデルで再評価します。次の単語の予測では数量や時間、増減の向きも考慮します。文字モデルの重みは圧縮したまま保持し、必要な分だけ計算時に展開します。
Morphe Managerで単独ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。Galaxy実機での速度・消費電力は未測定です。

* `日本語入力・予測変換を改善しSamsung絵文字に統一` を更新しました。

# [2.0.1](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.1) (2026-12-27)

Microsoft SwiftKey Beta 9.13.16.4 向け。64 MiB級の予測で、入力の変化に合わせて計算を再利用し、迷う候補だけ前後の文を広げて比較します。候補の語尾やすでに有力な先頭候補を保護します。アプリごとに明示的な候補選択を一時学習し、追加の学習データはプロセス終了時に消えます。パスワード欄や学習禁止の入力欄は対象外です。
Morphe Managerで単独ソースを更新し、未加工の9.13.16.4に日本語入力パッチを再適用してください。Galaxy実機での動作と消費電力は未確認です。

* `日本語入力・予測変換を改善しSamsung絵文字に統一` を更新しました。

# [2.0.0](https://github.com/hiro191u3n2/hiro-morphe-patches/releases/tag/hiro-swiftkey-v2.0.0) (2026-12-27)

Microsoft SwiftKey Beta 9.13.16.4 専用の独立ソースです。日本語予測とSamsung絵文字、解析停止、ロックフリーMessageQueueの3項目を収録しています。
「設定」→「入力」の予測AI欄とスペースキーのドットで動作状態が分かります。緑は通常、水色は64 MiB級、黄は32 MiB級、オレンジは16 MiB級、赤は停止、灰色は読み込み中です。「色の見方」で各段階の説明と試験結果を確認できます。
Morphe Managerでこの単独版を選び、未加工の9.13.16.4に「日本語入力・予測変換を改善しSamsung絵文字に統一」を再適用してください。同じ項目が入った旧総合版との重複選択は避けてください。Galaxy実機では未確認です。

* **Microsoft SwiftKey Beta Keyboard:** 「テレメトリ・解析・エラー報告を停止」を追加しました。
* **Microsoft SwiftKey Beta Keyboard:** 「ロックフリーMessageQueueを有効化（SwiftKey Beta）」を追加しました。
* **Microsoft SwiftKey Beta Keyboard:** 「日本語入力・予測変換を改善しSamsung絵文字に統一」を追加しました。
* **Microsoft SwiftKey Beta:** 「テレメトリ・解析・エラー報告を停止」を追加しました。
* **Microsoft SwiftKey Beta:** 「ロックフリーMessageQueueを有効化（SwiftKey Beta）」を追加しました。
* **Microsoft SwiftKey Beta:** 「日本語入力・予測変換を改善しSamsung絵文字に統一」を追加しました。
* **SwiftKey Beta:** 「テレメトリ・解析・エラー報告を停止」を追加しました。
* **SwiftKey Beta:** 「ロックフリーMessageQueueを有効化（SwiftKey Beta）」を追加しました。
* **SwiftKey Beta:** 「日本語入力・予測変換を改善しSamsung絵文字に統一」を追加しました。
