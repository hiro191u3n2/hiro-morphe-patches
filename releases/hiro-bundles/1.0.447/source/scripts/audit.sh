#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${MORPHE_CLI:?}" "${INPUT_BASE:?}" "${INPUT_SPLITS:?}" "${BASE_MPP:?}" "${BASE_STANDALONE:?}"
out="${OUT:-out}"
card=現在の天気ウィジェットの気温を大きく表示
others=(現在の天気ウィジェットの文字崩れを補正 天気ホームの不要な欄を非表示 時間別予報と週間予報を開いた状態で表示 画面点灯中に現在の天気を10分ごとに更新)
java -m jdk.compiler/com.sun.tools.javac.Main -cp "$MORPHE_CLI" -d scripts scripts/{CheckMethods,VerifyApkSignature,CheckRendererCalls}.java
run() { python3 scripts/run_patch.py "$MORPHE_CLI" "$@"; }
single="$out/Yahoo_Weather_Live_Card_11.39.0_v1.0.3.mpp"
aggregate="$out/Hiro_Morphe_Patches_v${VERSION:-1.0.447}.mpp"
run "$single" "$INPUT_BASE" "$out/applied-single" "$card"
run "$aggregate" "$INPUT_SPLITS" "$out/applied-splits" "${others[@]}" "$card"
if [[ -z "${PREVIOUS_SINGLE:-}" ]]; then
    PREVIOUS_SINGLE="$out/control-single/methods.tsv"
    run "$BASE_STANDALONE" "$INPUT_BASE" "$out/control-single" "$card"
fi
if [[ -z "${PREVIOUS_ALL:-}" ]]; then
    PREVIOUS_ALL="$out/control-splits/methods.tsv"
    run "$BASE_MPP" "$INPUT_SPLITS" "$out/control-splits" "${others[@]}" "$card"
fi
python3 scripts/check_scope.py "$PREVIOUS_SINGLE" "$out/applied-single/methods.tsv" "$PREVIOUS_ALL" "$out/applied-splits/methods.tsv"
python3 scripts/check_apk.py "$(dirname "$PREVIOUS_SINGLE")/patched.apk" "$out/applied-single/patched.apk" "$(dirname "$PREVIOUS_ALL")/patched.apk" "$out/applied-splits/patched.apk"
for scenario in single splits; do
    control="$PREVIOUS_SINGLE"; if [[ "$scenario" == splits ]]; then control="$PREVIOUS_ALL"; fi
    java -Xmx220m -XX:+UseSerialGC -cp "$MORPHE_CLI:scripts" CheckRendererCalls "$(dirname "$control")/patched.apk" "$out/applied-$scenario/patched.apk"
done
if [[ -n "${SCHEDULE_CHECKER_CLASSPATH:-}" ]]; then
    java -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -Xmx300m -cp "$MORPHE_CLI:$SCHEDULE_CHECKER_CLASSPATH" VerifyLiveSchedule "$INPUT_BASE" "$aggregate" "$out/applied-splits/patched.apk" > "$out/scheduler-regression.log"
fi
