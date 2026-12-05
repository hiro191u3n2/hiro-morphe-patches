# 1.0.452の再ビルド

`source` ディレクトリでJDK 21、Python 3.11以降、Info-ZIPを使用する。親バンドルは公式v1.0.451、SHA-256 `9381e23766000808350fddc8d31e07d363d504edd7a2c01506ef36d1caaa0975` を使用した。以下のファイル名で同じディレクトリに配置する。

| ファイル | 取得元 | SHA-256 |
| --- | --- | --- |
| morphe.jar | Morphe Desktop 2.3.0-dev.3 all.jar | 2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce |
| cli.jar | Morphe Desktop 2.6.3 all.jar | 21f8c7a3f92a809d1d0f1927e6cd132eb3c0b5cc044341f55a3892ae90254628 |
| r8-8.7.18.jar | Google R8 releases 8.7.18 の r8.jar | badba8e0fd96dc9f41f53a0686f20fc08f1172a9816461fec13b6635b7c883fa |
| android.jar | Reginer/aosp-android-jar の android-36/android.jar | 231e29e345e85c7107bde3e08ece052c067ebbe9d72256f036b9a126e4dde0f6 |

```bash
export TOOLS=/path/to/tool-directory
export ANDROID_API_JAR="$TOOLS/android.jar"
export MORPHE_CLI="$TOOLS/cli.jar"
export BASE_MPP=/path/to/Hiro_Morphe_Patches_v1.0.451.mpp
export OUT="$(pwd)/out"
export BUILD_TIMESTAMP=2026-12-05T05:55:00
java scripts/MakeJavaBase.java "$TOOLS/java-base.jar"
bash scripts/build.sh
```

符号化した日時と同じInfo-ZIP実装を用いて出力を比較できる。対象アプリを用意した環境では `INPUT_BASE` に元のbase.apk、`INPUT_SPLITS` に元の4分割を含むAPKSを設定し、`bash scripts/audit.sh` と `bash scripts/audit-providers.sh` を実行する。各選択を独立に適用する構成と5選択をまとめて適用する構成の両方を、同じ元アプリ・同じ選択で適用したv1.0.451と比較する。
