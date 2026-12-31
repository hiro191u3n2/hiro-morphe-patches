# Hiro v1.0.615 での Knot 3.4.0-beta4 のピュアブラック背景補正

LINE 26.20.0 で使用する「LINEのピュアブラック背景を補正」を更新しました。修正の内容と使い方は notes.md に記載しています。

この版では Hiro v1.0.614 の extensions/knot_pure_black.mpe と配布情報を差し替えます。パッチ定義、選択名、初期設定、対応する Knot のバージョンはそのままです。host の Java ソースは参照用です。旧版と同じホスト定義を MPP から直接引き継ぎます。

## 再構築とテスト

JDK 21、Python 3、Bash、unzip、Zstandard が必要です。inputs.sha256 に記載の名前で各入力を用意し、Android SDK Build Tools 37.0.0 の dexdump を dexdump、dex-tools v2.4 の lib を d2j にリンクします。old.mpp は Hiro 1.0.614、original.apk は Knot 3.4.0-beta4、morphe.jar は Morphe Desktop 2.7.0 all です。配布元の APK や MPP は同梱していません。

1. bash build.sh で拡張 DEX と MPP を作成し、変更されたファイルが上記の2件だけであることを確認します。配布差分を復元して元の候補と比較します。
2. bash check-runtime.sh で完成した拡張 DEX を JVM に変換し、模擬 Android 環境で確認します。
3. bash apply.sh で Android 向けの定義を確認し、単独・標準・一括・逆順・他のパッチとの組み合わせを検証します。旧版との比較では、ピュアブラック以外の23件を選択した beta4 と、対応する22件すべてを選択した beta2 および beta3 について、出力 DEX の一致を確認します。標準では順番に処理します。リソースに余裕がある場合は JOBS=2 bash apply.sh で2件ずつ実行できます。
4. python3 stage.py で配布ファイルを outgoing にまとめます。

Android 向けの定義の試験では、パッチの DEX から取り出した定義を JVM 形式に変換して Morphe Desktop で使用します。端末での LINE の画面表示は別途確認が必要です。
