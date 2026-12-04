#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${MORPHE_CLI:?Supply Morphe CLI jar}"
: "${INPUT_BASE:?Supply stock Yahoo base APK}"
: "${INPUT_SPLITS:?Supply stock Yahoo APKS}"
: "${VERSION:?Supply aggregate version}"
out="${OUT:-out}"
new=現在の天気ウィジェットの気温を大きく表示
aggregate="$out/Hiro_Morphe_Patches_v$VERSION.mpp"
single="$out/Yahoo_Weather_Live_Card_11.39.0_v1.0.0.mpp"
java -m jdk.compiler/com.sun.tools.javac.Main -cp "$MORPHE_CLI" -d scripts scripts/{CheckMethods,VerifyApkSignature}.java
run() { python3 scripts/run_patch.py "$MORPHE_CLI" "$@"; }
run "$single" "$INPUT_BASE" "$out/applied-single" "$new"
run "$aggregate" "$INPUT_SPLITS" "$out/applied-splits" "$new" 現在の天気ウィジェットの文字崩れを補正 天気ホームの不要な欄を非表示 時間別予報と週間予報を開いた状態で表示
if [[ -n "${BASE_MPP:-}" ]]; then
    java -Xmx220m -XX:+UseSerialGC -cp "$MORPHE_CLI:scripts" CheckMethods "$INPUT_BASE" "$out/stock-methods.tsv"
    run "$BASE_MPP" "$INPUT_BASE" "$out/prior-three" 現在の天気ウィジェットの文字崩れを補正 天気ホームの不要な欄を非表示 時間別予報と週間予報を開いた状態で表示
    python3 scripts/verify_scope.py "$out/stock-methods.tsv" "$out/prior-three/methods.tsv" "$out/applied-single/methods.tsv" "$out/applied-splits/methods.tsv"
fi
