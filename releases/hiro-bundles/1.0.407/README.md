# X 12.46.1-prod.01 / Hiro 1.0.407

HiroのNewX用7件を新しい分割APKに対応させました。対象コードは312461001です。Piko日本語化とHiro表示設定には、Piko 3.12.0-dev.7でNewX設定を導入する項目を併用します。元のAPKは配布物に含めません。

戻る操作は、Xが終了確認用の処理を削除したため、MainActivityのAndroidXディスパッチャーに低優先のコールバックを登録します。現在の画面、2段のナビゲーション履歴と選択中のタブを確認し、対象のルートでホームを選択してタスクを終了します。件数整形は新版の共通フォーマッターと独自表示7か所に対応します。動画リンクは新しいFromIdコンストラクターにリンク中のpostIdを渡します。

検証結果と元APKM・配布用MPPのSHA-256はqa.jsonに記録しています。12.46.1でHiro全7件とPikoの3件、そのClone併用、全桁表示単独を検証しました。12.43.0ではPiko dev.5とHiro全7件で回帰試験を実施しました。実機のUIは未確認です。

公開用の差分は、1.0.406のMPPから次のコマンドで復元できます。

```sh
zstd -d --long=26 --patch-from=Hiro_Morphe_Patches_v1.0.406.mpp delta.zst -o Hiro_Morphe_Patches_v1.0.407.mpp
sha256sum Hiro_Morphe_Patches_v1.0.407.mpp
```
