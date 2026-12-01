set -eu
name=既読履歴を5日間保存・受信メッセージに既読時刻を表示
mpp=build/Hiro_Morphe_Patches_v1.0.418.mpp
for mode in solo all; do
  extras=()
  if [[ "$mode" = all ]]; then
    extras=(-e トークリストの順番を固定 -e トークリストの検索バーを非表示 -e トーク画面の3項目を個別に非表示 -e 通話中の別着信を通常の呼び出しにする)
  fi
  tc/jdk/bin/java -Xmx650m -jar tc/morphe.jar patch -p "$mpp" --exclusive -e "$name" "${extras[@]}" --validate -t "build/tmp-$mode" -r "build/$mode.json" -o "build/$mode.apk" Knot.apk >"build/$mode.log" 2>&1
done
