# Knot 3.4.0-beta4 のピュアブラック背景補正

LINE 26.20.0で、ピュアブラック使用時に設定画面やトーク一覧などの背景に残る暗い灰色を黒に補正します。文字や画像、区切り線、吹き出しの色は変更対象に含めていません。
Morphe Managerでひろ総合をv1.0.614に更新し、未加工のKnot 3.4.0-beta4に「LINEのピュアブラック背景を補正」と使用中の項目を適用してください。新しい項目は初期選択済みです。
Knotの「外観」→「テーマ」で「AMOLEDテーマを適用する」をオン、LINEの「ダークモードでは『ブラック』着せかえを適用」をオフにして、LINEを再起動してください。

## 適用範囲

LINE 26.20.0 のメインプロセスで、AMOLEDテーマが有効なときにレイアウトの背景を調べます。対象は primaryBackground または primarySurface が指定されたコンテナです。設定画面のルートとカバーは画面生成後にも補正します。単色の #111111 だけに限定し、フィルター、状態変化、着色がある背景は保持します。画面や設定内容を記録しません。設定ファイルの場所を取得できなかった場合は設定の再読込時に再試行します。

## 再構築とテスト

JDK 21、Python 3、Bash、unzip、Zstandard が必要です。inputs.sha256 の各入力を用意し、Android SDK 37.0.0 の dexdump を dexdump、dex-tools v2.4 の lib を d2j にリンクします。old.mpp は Hiro 1.0.613、original.apk は Knot 3.4.0-beta4、morphe.jar は Morphe Desktop 2.7.0 all です。元アプリは含みません。

1. bash build.sh でMPPと配布差分を作成します。
2. bash check-host.sh でAndroid向けの定義を検証します。
3. bash check-runtime.sh で完成した拡張DEXをJVMに変換し、模擬Android環境で背景色、対象外の要素、設定切り替え、レイアウトの再利用を確認します。
4. bash apply.sh で新旧バージョンの適用結果を比較します。
5. python3 stage.py で配布ファイルをまとめます。

端末でのLINE画面の確認は別途必要です。
