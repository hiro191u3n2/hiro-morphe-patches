# MPPの再ビルドとAPK適用試験

JDK 21、Python 3.11以降、Info-ZIPが必要です。ビルド時は以下を同じツールディレクトリに用意します。

| ファイル名 | ツール | SHA-256 |
| --- | --- | --- |
| provider-cli.jar | Morphe Desktop 2.3.0-dev.3 all.jar | 2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce |
| cli.jar | Morphe Desktop 2.6.3 all.jar | 21f8c7a3f92a809d1d0f1927e6cd132eb3c0b5cc044341f55a3892ae90254628 |
| r8-8.7.18.jar | Google R8 8.7.18 | badba8e0fd96dc9f41f53a0686f20fc08f1172a9816461fec13b6635b7c883fa |
| android.jar | Android API 36 SDK | d9eb9da824d9e247a352f570f01e1169e725b2954bca9e283a71786c59b59f9a |

`$BASE` に配布済みの基準MPP、`$TOOLS` にツールディレクトリ、`$OUT` に生成先を指定します。下記はリリースの `source` ディレクトリで実行します。基準バージョン、生成バージョン、タイムスタンプをMPPのマニフェストと揃えます。

```sh
java scripts/MakeJavaBase.java "$TOOLS/java-base.jar"
python3 scripts/build.py --update --base "$BASE" --tools "$TOOLS" --out "$OUT" \
    --base-version "$BASE_VERSION" --version "$VERSION" --stamp "$BUILD_TIMESTAMP"
```

実APKの試験に、Yahoo!天気 11.39.0の元の4分割APKSと、その中の `base.apk`、Android SDKの `aapt2` を用意します。`$REPO` はこのリポジトリのルートです。テストで作った署名済みAPKは検証作業ディレクトリに出力します。

```sh
python3 qa/build-framework-parents.py "$TOOLS" "$OUT/platform-parents"
python3 qa/test-packaging.py --delta-verifier VerifyRadarLocationUpdate --mpp "$OUT/Hiro_Morphe_Patches_v$VERSION.mpp" \
    --prior-mpp "$BASE" --base "$BASE_APK" --splits "$APKS" --cli "$TOOLS/cli.jar" --repo "$REPO" \
    --work "$OUT/test" --aapt "$AAPT2" --frameworkparents "$OUT/platform-parents/classes.dex"
```

テストは、レーダー単独と従来5パッチを含む6選択でMorpheの実適用・再構築・署名を確認します。DEXのメソッド・フィールド参照、拡張DEXと適用後のコード一致、ウィジェットの登録・セル数・レイアウト・時刻表示の位置を検査します。6選択の試験には過去のv1.0.460の現在天気ウィジェットの検証も含めています。

位置取得の修正版 v1.0.465 は、基準版 v1.0.464（SHA-256 `c8946e57a95370b67ed51b0b473f900a06dfa88b2c8df5b3725b2b0e57552208`）から作成します。配布用MPPでは、バージョン・時刻のマニフェストと雨雲レーダーの拡張DEXを更新します。上記の位置修正用比較では、レーダーのスケジュールと全パッチの登録、リソース、他アプリの拡張ファイルが基準版と一致することも確認します。

位置修正の比較は座標を持つ地図キャッシュ処理も対象に含み、更新されるクラスを `RadarArea`、`RadarSource`、`RadarRenderer` とそれらの内部クラスに限定します。
