# NewXのタイムラインカテゴリ設定の保持

Hiro Morphe Patches 1.0.461 は、X 12.48.1-prod.01 の起動時にカテゴリ設定が消去される処理と、期限切れによる消去への分岐を特定して変更します。設定の保存と手動リセットに使用する処理も照合し、対象の命令が一意に検出できた場合にのみ適用します。以前から対応していた12.43.0-prod.01、12.46.1-prod.01には従来の処理を使用します。

## ビルド

1.0.460の配布MPP、Python 3.11以降、JDK、Info-ZIP、Morphe Desktop、D8を使用します。下記の各JARを同じディレクトリに配置してください。 `java-base.jar` と `android.jar` はD8のライブラリ入力です。

```sh
python3 scripts/build.py \
  --source src --out out --tools "$TOOL_DIR" \
  --base "$ORIGINAL_MPP" --base-version 1.0.460 --version 1.0.461 \
  --stamp 2026-12-06T07:45:00
```

| ビルド入力 | SHA-256 |
| --- | --- |
| morphe.jar | `2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce` |
| r8-8.7.18.jar | `badba8e0fd96dc9f41f53a0686f20fc08f1172a9816461fec13b6635b7c883fa` |
| java-base.jar | `d2d48d5ccf7d93dca033ab8960cb91f582084fc3ea8506bbcdac802380b25446` |
| android.jar | `231e29e345e85c7107bde3e08ece052c067ebbe9d72256f036b9a126e4dde0f6` |
