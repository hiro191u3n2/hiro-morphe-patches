# Knotの送信取消表示　Hiro 1.0.522

Morphe Managerで元のKnot 3.3.0または3.2.0に「送信取消の赤色表示と自分の取消メッセージの非表示」を適用してください。Knotの「プライバシー」→「メッセージ」で「送信取消を無効化」をオンにすると、次の2項目を個別に使えます。初期設定はどちらもオンです。

- **相手の送信取消を赤く表示**　受信側の吹き出しに約25%の赤を重ね、元のマークを「送信取消」の見出しに置き換えます。本文と長押し操作はそのままです。時刻をタップすると従来の取り消し時刻の確認操作を使えます。オフにするとKnotの元の表示に戻ります。
- **自分の通知なし取消で吹き出しを消す**　自分が通知なしで取り消したことをLINE側で確認できた場合に限り、元の取消処理を通します。通常の取消や送信失敗には適用しません。オフにすると以降はKnotの従来動作に戻ります。すでに消えた本文は復元されません。過去のKnot履歴は通知の有無を区別できないため、一括処理しません。

## 対象と検証

LINE 26.19.2の画面構造と取消処理を確認しました。新しい通信やLINEデータベースへの直接書き込みはありません。取消保護が受け取った自分の取消イベントで通知なしの条件が一致したときだけ、Knotの既存の分岐で標準処理へ渡します。形式が不明なときはKnotの動作を保ちます。表示の判別には送受信別のビューを使い、再利用の前に吹き出しの背景と余白を戻します。

Android 17相当のRobolectricで画面と設定をテストし、取消条件は模擬データで検証しました。2つのKnot APKで単独と全14項目の適用、再構築、DEXの参照先を検査しました。実機での送受信と描画は未確認です。

## 再現手順

JDK 21、Android API 37、D8、Morphe Desktop、Python 3を使用します。検証時のツールと元ファイルのSHA-256は qa.json に記録しています。tools に android.jar、r8.jar、desktop.jar を用意してください。

```sh
bash build.sh base.mpp tools candidate.mpp 1.0.522 $(python3 -c 'import json; print(json.load(open("qa.json"))["created_at"])')
bash qa.sh /path/to/robolectric
CLI=$(realpath tools/desktop.jar) bash qa/patch.sh candidate.mpp /path/to/Knot.apk test-solo solo
CLI=$(realpath tools/desktop.jar) bash qa/patch.sh candidate.mpp /path/to/Knot.apk test-all all
java -cp tools/desktop.jar buildtools/VerifyRecall.java candidate.mpp test-solo/out.apk test-all/out.apk
```

qa.sh は Robolectric 用ディレクトリ内の compile/android-all.jar、libs 配下のテスト依存ライブラリ、sdk 配下の Android 17 用計測済み jar を使用します。元のAPKやユーザーのトーク履歴は含みません。
