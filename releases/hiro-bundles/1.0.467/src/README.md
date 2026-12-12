# Knot 3.3.0 ／ LINE 26.19.2

Hiro 1.0.466 の他アプリを維持し、Knot の13項目を 3.3.0 と 3.2.0 に対応させます。通話中の着信制御は 3.3.0 本体を使用するため、Hiro の旧項目を配布一覧と実行コードから削除しました。3.2.0 本体にはこの設定がありません。通知の受信先を再検索する処理は 3.2.0 でのみ使用します。3.3.0 の通話設定は初期オフです。

## ビルド

JDK 21、Morphe Desktop 2.7.0、R8 8.13.17、Python 3、zip、unzip を使用しました。CLI と R8 には対応する JAR の絶対パスを指定します。KNOT_CLASSES は Knot 3.3.0 のホスト検査用 LineVersion と mapping 配下のコンパイル先です。ソースは 2b-zipper/Knot のタグ v3.3.0（8bfa30d1）です。ホスト検査用の依存関係は 1.0.434 の qa/host、Android SDK、libxposed API 102、DexKit 2.3.0、FlatBuffers と Kotlin 標準ライブラリを使います。ビルド時には配布対象の APK を入力しません。

```sh
bash build.sh /path/to/Hiro_Morphe_Patches_v1.0.466.mpp /path/to/empty-build-directory
```

対応表は検証済みの LINE 26.19.2 のみで読み込みます。3.3.0 の解析結果687項目のうち、初期値と異なる550項目を設定し、MappingCheck で初期値を含め全項目を比較します。3.2.0 に存在しないフィールドを参照しないように、適用時に使用しない側のテーブルを除去します。未知の LINE ビルドでは引き続き Knot の標準解決処理を使用します。

## 検証

test_matrix.py は元の3.2.0／3.3.0の全選択、3.3.0の単独13通りと組み合わせ5通りを実行します。VerifyOutput は全選択の署名と各出力内のクラス、メンバー参照、リソース、選択行と通知処理を確認します。check.py は androguard 4.1.4 を使用します。

```sh
python3 qa/test_matrix.py "$MPP" "$KNOT32" "$KNOT33" "$TEST_OUTPUT"
java -cp "$CLI:$BUILD/qa" VerifyOutput "$KNOT32" "$KNOT33" "$TEST_OUTPUT"
java -cp "$CLI:$BUILD/qa" VerifyFcm "$LINE_BASE"
python3 check.py "$TEST_OUTPUT/32.apk" "$TEST_OUTPUT/33.apk"
```

実機上の LINE の起動、着信時の相手側の音、プッシュ通知、画面操作は未確認です。
