#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${MORPHE_CLI:?}" "${INPUT_BASE:?}" "${INPUT_SPLITS:?}" "${VERSION:?}"
out="${OUT:-out}"
new=画面点灯中に現在の天気を10分ごとに更新
old=(現在の天気ウィジェットの文字崩れを補正 天気ホームの不要な欄を非表示 時間別予報と週間予報を開いた状態で表示 現在の天気ウィジェットの気温を大きく表示)
java -m jdk.compiler/com.sun.tools.javac.Main -cp "$MORPHE_CLI" -d scripts scripts/{CheckMethods,VerifyApkSignature}.java
run() { python3 scripts/run_patch.py "$MORPHE_CLI" "$@"; }
run "$out/Yahoo_Weather_Screen_Refresh_11.39.0_v1.0.0.mpp" "$INPUT_BASE" "$out/applied-single" "$new"
run "$out/Hiro_Morphe_Patches_v$VERSION.mpp" "$INPUT_SPLITS" "$out/applied-splits" "$new" "${old[@]}"
if [[ -z "${STOCK_RECORDS:-}" ]]; then
    STOCK_RECORDS="$out/stock-methods.tsv"
    java -Xmx220m -XX:+UseSerialGC -cp "$MORPHE_CLI:scripts" CheckMethods "$INPUT_BASE" "$STOCK_RECORDS"
fi
if [[ -z "${PREVIOUS_RECORDS:-}" ]]; then
    run "${BASE_MPP:?}" "$INPUT_BASE" "$out/prior" "${old[@]}"
    PREVIOUS_RECORDS="$out/prior/methods.tsv"
fi
python3 scripts/verify_scope.py "$STOCK_RECORDS" "$PREVIOUS_RECORDS" "$out/applied-single/methods.tsv" "$out/applied-splits/methods.tsv"
