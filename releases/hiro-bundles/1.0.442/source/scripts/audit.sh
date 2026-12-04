#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${MORPHE_CLI:?Provide path to Morphe CLI jar}"
: "${BASE_MPP:?Provide verified prior aggregate}"
: "${VERSION:?Provide current aggregate version}"
: "${INPUT_BASE:?Provide current version base APK}"
: "${INPUT_SPLITS:?Provide 4-module APKS}"
out="${OUT:-out}"
bundle="$out/Hiro_Morphe_Patches_v$VERSION.mpp"
standalone="$out/Yahoo_Weather_Expanded_Forecasts_11.39.0_v1.0.0.mpp"
new=時間別予報と週間予報を開いた状態で表示
home=天気ホームの不要な欄を非表示
widget=現在の天気ウィジェットの文字崩れを補正
java -m jdk.compiler/com.sun.tools.javac.Main -cp "$MORPHE_CLI" -d scripts scripts/{CheckMethods,VerifyApkSignature}.java
if [[ ! -e "$out/baseline.tsv" ]]; then
    java -Xmx220m -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -cp "$MORPHE_CLI:scripts" CheckMethods "$INPUT_BASE" "$out/baseline.tsv"
fi
run_patch() { python3 scripts/run_patch.py "$MORPHE_CLI" "$@"; }
run_patch "$bundle" "$INPUT_SPLITS" "$out/full-splits" "$new"
run_patch "$standalone" "$INPUT_BASE" "$out/single" "$new"
for case in widget home both; do
    case "$case" in
        widget) old=("$widget");;
        home) old=("$home");;
        both) old=("$home" "$widget");;
    esac
    if [[ ! -e "$out/$case/control.tsv" ]]; then
        run_patch "$BASE_MPP" "$INPUT_BASE" "$out/$case" "${old[@]}"
        mv "$out/$case/methods.tsv" "$out/$case/control.tsv"
    fi
    run_patch "$bundle" "$INPUT_BASE" "$out/$case-new" "${old[@]}" "$new"
done
python3 scripts/compare_selections.py "$out"
