# Hiro 1.0.499 ｜ Knotの通話音質

Knot 3.3.0／3.2.0向け。LINE 26.19.2の1対1音声通話で使用します。元のKnot APKに「通話の送受話音量・声の補正を調整」を適用し、通話中の「音量・音質」を開いてください。

- 設定済みの出力先は「カスタム」で従来の設定を維持します。「高音質（推奨）」に切り替えると、送受話の雑音抑制と音量・声質の自動調整を試せます。新しい出力先では最初から高音質です。
- ナチュラルでは相手の声へのAI処理を省略します。最高音質では残響や呼気を抑える処理を追加します。騒音環境向けでは小さな音の持ち上げを抑えます。カスタムでは調整の強さや送受話別の効果を指定できます。
- 低遅延モードでは追加の送受話AIを両方休止します。補正の一時停止は当該通話限りです。通話品質情報の周波数は端末のPCM経路、時間は処理1回ごとの移動平均です。通信の帯域・往復時間・バッファ待ち時間は表示していません。
- マイクと再生のAIには独立した処理状態を持たせています。モノラルPCM16、8～96 kHzの100 Hz単位に対応します。範囲外の受話音声にはAIを適用せず、音声をそのまま次の処理に渡します。送話は既存の端末標準／簡易雑音抑制への切替を維持しています。
- 16 kHz以上の受話音に倍音を合成する試験機能は初期オフです。失われた原音を特定する機能はありません。残響低減は声の後の減衰部分を控えめに抑えます。エコー抑制はスピーカー通話時に対応端末で使えます。
- 追加処理は端末内で完結し、通話音声をファイルに保存・送信しません。既存のLINE通話フック、Knot設定登録、対応バージョン、対象アプリ一覧を維持し、通信コーデックやビットレートは変更しません。
- [新旧モデルの比較](qa/model-comparison.md) に音質指標と遅延を記載しています。低帯域で打鍵音が混じる場合は、受話のAI雑音除去をオフにして比較してください。

## ビルドと検証

JDK 21、Bash、Python 3、unzipを使用します。TOOLSに以下の3ファイルを配置してください。desktop.jarはMorphe Desktop 2.3.0-dev.3のall jarです。使用したSHA-256はqa.jsonに記載しています。

    bash build.sh /path/to/Hiro_Morphe_Patches_v1.0.498.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.499.mpp 1.0.499 2026-12-13T15:40:40

変更対象はextensions/knot_call_audio.mpeとマニフェストです。以前の拡張にあるバージョン別のCallAudioBridgeとCallAudioOptionsはそのまま引き継ぎます。stubsはコンパイルとホスト試験だけに使います。

Robolectric 4.18.1の依存jarをROBO/libs、コンパイル用android-all.jarをROBO/compile、API 37用android-all-instrumented（17-robolectric-16653203-i7）をROBO/sdkに配置してください。CLIをMorpheの実行jarへの絶対パスとして環境変数に指定します。

    bash qa.sh "$ROBO" "$JAVA_HOME"
    bash qa/patch.sh "$MPP" "$KNOT33" results/33-all all
    bash qa/patch.sh "$MPP" "$KNOT33" results/33-solo solo
    bash qa/patch.sh "$MPP" "$KNOT32" results/32-all all
    bash qa/patch.sh "$MPP" "$KNOT32" results/32-solo solo
    javac -proc:none -cp "$TOOLS/desktop.jar" -d results buildtools/VerifyAudio.java
    java -cp "results:$TOOLS/desktop.jar" VerifyAudio "$MPP" "$BASE_MPP" results/*/out.apk

Android 17相当のホスト試験に加え、元のKnotの各APKに単独・全13項目で適用して再構築しました。ログイン済みの実機、通話相手の端末、Bluetooth、電池消費は未検証です。

## 高音質モード全体の確認

qa/full_results.jsonは、基本・追加の音源に対して高音質モードのAI、音量と周波数の補正を通した出力です。実際の発話中の音声を10 msずつ入力し、マイクと受話の双方を確認しました。基本試験の受話側では雑音を加えた6条件全てで未処理入力より発話中のSI-SDRが向上しました。追加試験で16 kHzの打鍵音を含む2条件では、未処理入力の方が高くなりました。音色を意図的に変える補正を含むため、波形比較だけで聴感を判断することはできません。

モデル比較の手順で両方の音源を生成した後に、同じCLASSESとFIXTURESを使います。

    javac -cp "$CLASSES" -d "$CLASSES" src/{VoicePcm,VoiceStudio}.java qa/FullStream.java
    python3 qa/full_stream.py "$CLASSES" "$FIXTURES"
