# Knot の設定に hiro マークを追加

ひろ総合 v1.0.475 は、Knot 3.3.0 と 3.2.0 で選択した機能の設定に青い「hiro」を表示します。対象は10パッチのスイッチ18件と操作項目2件です。設定を追加しない3パッチのみを選んだ場合、表示用コードは組み込まれません。

設定画面の行が作られると、HiroBadge は対象キーと元のタイトルが一致したときだけ文字列の末尾に ReplacementSpan を追加します。検索用タグ、設定キー、既存のリスナーは変更しません。バッジの色は LINE のタイトル色に合わせて切り替わります。

## ビルド

v1.0.474 の配布済み MPP を使用します。JDK 21、Bash、zip、unzip、Python 3 と次の JAR が必要です。環境変数にはそれぞれ絶対パスを指定してください。

| 変数 | ファイル | SHA-256 |
| --- | --- | --- |
| CLI | Morphe Desktop 2.7.0 | 7d6a28a58bd772f80646f6c4aa3bf5fae7836ded0702705750a5bd5d6144b583 |
| R8 | R8 8.13.17 | d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74 |
| ANDROID_JAR | Android SDK android.jar | 4566663c3876e022b4fa4ced8c8697c4ab1688267f090114fd92d027b32e619b |

```sh
bash build.sh /path/to/Hiro_Morphe_Patches_v1.0.474.mpp "$WORK" 2026-12-12T17:55:27
MPP="$WORK/Hiro_Morphe_Patches_v1.0.475.mpp"
python3 qa/test_matrix.py "$MPP" "$KNOT32" "$KNOT33" "$TEST_OUT"
java -cp "$CLI:$WORK/qa" VerifyOutput "$KNOT32" "$KNOT33" "$TEST_OUT"
python3 qa/verify_badge.py "$MPP" "$TEST_OUT"
```

WORK と TEST_OUT は空の出力先、KNOT32 と KNOT33 は元の APK です。verify_badge.py は androguard 4.1.4 を使います。ui-test/BadgeTest.java は Robolectric 4.18.1 と JUnit 4 を使う描画試験です。runtime と stubs をテスト用にコンパイルし、Android 16 と 17 のネイティブグラフィックスで実行しました。実機の LINE 設定画面での表示は未確認です。
