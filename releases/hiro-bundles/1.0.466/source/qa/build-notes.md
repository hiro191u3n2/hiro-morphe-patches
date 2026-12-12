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
    --base-version "$BASE_VERSION" --version "$VERSION" --stamp "$BUILD_TIMESTAMP" \
    --description "Yahoo! Weather radar widget: larger red location marker."
```

実APKの試験に、Yahoo!天気 11.39.0の元の4分割APKSと、その中の `base.apk`、Android SDKの `aapt2` を用意します。`$REPO` はこのリポジトリのルートです。テストで作った署名済みAPKは検証作業ディレクトリに出力します。

```sh
python3 qa/build-framework-parents.py "$TOOLS" "$OUT/platform-parents"
python3 qa/test-packaging.py --delta-verifier VerifyRadarMarkerUpdate --mpp "$OUT/Hiro_Morphe_Patches_v$VERSION.mpp" \
    --prior-mpp "$BASE" --base "$BASE_APK" --splits "$APKS" --cli "$TOOLS/cli.jar" --repo "$REPO" \
    --work "$OUT/test" --aapt "$AAPT2" --frameworkparents "$OUT/platform-parents/classes.dex"
```

テストは、レーダー単独と従来5パッチを含む6選択でMorpheの実適用・再構築・署名を確認します。DEXのメソッド・フィールド参照、拡張DEXと適用後のコード一致、ウィジェットの登録・セル数・レイアウト・時刻表示の位置を検査します。6選択の試験には過去のv1.0.460の現在天気ウィジェットの検証も含めています。

v1.0.466は配布済みのv1.0.465（SHA-256 `0a2d299e254998860bdc76f608155550d050defad95360f6cb15f0d6bdaf70fd`）を基準として、タイムスタンプ `2026-12-12T06:05:52` でビルドしました。検証済みのMPPのSHA-256は `c7f80cf3c1b10d253de58cb042827c2e93a5859467534fafd0af98a5ec5c3df7` です。

`VerifyRadarMarkerUpdate` は、MPP内の531項目を比較し、マニフェスト、レーダーの拡張DEX、レーダーのリソースZIPに差分を限定します。実行コードは `RadarRenderer.annotate`、リソースは `hiro_radar_sample.xml` だけが変わります。選択画面のコンパイル後のベクターは `aapt2` で検査します。

Robolectric 4.18.1のAndroid 16・17相当で、`qa/run-platform.sh` の描画テストに実際に適用したAPKのリソースを使用します。`RadarMarkerTest` は直径、中心位置、白い縁、選択画面を検査し、`MarkerPersistenceTest` は旧画像の更新から通信失敗時の再表示までを検査します。従来の測位と移動の試験は `qa/area/run.sh` と `qa/movement/run.sh` です。
