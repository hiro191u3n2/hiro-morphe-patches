#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${MORPHE_CLI:?}" "${INPUT_BASE:?}" "${INPUT_SPLITS:?}" "${VERSION:?}" "${BASE_MPP:?}"
out="${OUT:-out}"
card=現在の天気ウィジェットの気温を大きく表示
schedule=画面点灯中に現在の天気を10分ごとに更新
others=(現在の天気ウィジェットの文字崩れを補正 天気ホームの不要な欄を非表示 時間別予報と週間予報を開いた状態で表示)
java -m jdk.compiler/com.sun.tools.javac.Main -cp "$MORPHE_CLI" -d scripts scripts/{CheckMethods,VerifyApkSignature,CheckCaptureDelta}.java
run() { python3 scripts/run_patch.py "$MORPHE_CLI" "$@"; }
single="$out/Yahoo_Weather_Live_Card_11.39.0_v1.0.1.mpp"
aggregate="$out/Hiro_Morphe_Patches_v$VERSION.mpp"
run "$single" "$INPUT_BASE" "$out/applied-single" "$card"
run "$aggregate" "$INPUT_SPLITS" "$out/applied-splits" "${others[@]}" "$card" "$schedule"
run "$aggregate" "$INPUT_BASE" "$out/applied-schedule" "$schedule"
run "$aggregate" "$INPUT_BASE" "$out/applied-pair" "$card" "$schedule"
if [[ -z "${SCHEDULE_CONTROL:-}" ]]; then
    SCHEDULE_CONTROL="$out/schedule-prior"
    run "$BASE_MPP" "$INPUT_BASE" "$SCHEDULE_CONTROL" "$schedule"
fi
cmp "$SCHEDULE_CONTROL/methods.tsv" "$out/applied-schedule/methods.tsv"
java -Xmx220m -XX:+UseSerialGC -cp "$MORPHE_CLI:scripts" CheckCaptureDelta "$out/applied-schedule/patched.apk" "$out/applied-pair/patched.apk"
if [[ -z "${STOCK_RECORDS:-}" ]]; then
    STOCK_RECORDS="$out/stock.tsv"
    java -Xmx220m -XX:+UseSerialGC -cp "$MORPHE_CLI:scripts" CheckMethods "$INPUT_BASE" "$STOCK_RECORDS"
fi
if [[ -z "${PREVIOUS_OUTPUT:-}" ]]; then
    PREVIOUS_OUTPUT="$out/previous"
    run "$BASE_MPP" "$INPUT_BASE" "$PREVIOUS_OUTPUT" "${others[@]}" "$card" "$schedule"
fi
python3 scripts/check_scope.py "$STOCK_RECORDS" "$PREVIOUS_OUTPUT/methods.tsv" "$out/applied-single/methods.tsv" "$out/applied-splits/methods.tsv"
for scenario in single splits; do
    control="$INPUT_BASE"; if [[ "$scenario" == splits ]]; then control="$PREVIOUS_OUTPUT/patched.apk"; fi
    java -Xmx220m -XX:+UseSerialGC -cp "$MORPHE_CLI:scripts" CheckCaptureDelta "$control" "$out/applied-$scenario/patched.apk"
done
