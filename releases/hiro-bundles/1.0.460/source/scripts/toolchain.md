# 1.0.460の再ビルド

`source` ディレクトリでJDK 21、Python 3.11以降、Info-ZIPを使用する。親バンドルは公式v1.0.459、SHA-256 `7e563faed8b5760250b4d8cc63e651c8a606f864b2d5f06b688abe1a56fff308` を使用した。以下のファイル名で同じディレクトリに配置する。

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
export BASE_MPP=/path/to/Hiro_Morphe_Patches_v1.0.459.mpp
export OUT="$(pwd)/out"
export BUILD_TIMESTAMP=2026-12-05T17:45:00
java scripts/MakeJavaBase.java "$TOOLS/java-base.jar"
bash scripts/build.sh
```

元のbase APKを `INPUT_BASE`、4分割を含む元のAPKSを `INPUT_SPLITS`、作成したMPPを `MPP` に絶対パスで指定し、`bash scripts/audit.sh` を実行する。更新パッチ単独、既存の5選択との併用の両方について、パッチ適用・署名・実際のDEX内の呼び出し先を検査する。

Android 16・17 のロジック試験は `ROBO_CLASSPATH`、`ROBO_SDK_DIR`、`ANDROID_ALL`、`WEATHER_APK` を設定した上で、以下を実行する。各試験は独立した一時ディレクトリでコンパイルする。

```bash
bash qa/schedule/test-schedule.sh
bash qa/schedule/test-work-bridge.sh
bash qa/schedule/test-area.sh
bash qa/offline/run-offline.sh
bash qa/status/run-status.sh
```
