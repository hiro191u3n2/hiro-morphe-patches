#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${MORPHE_CLI:?}" "${INPUT_BASE:?}" "${INPUT_SPLITS:?}" "${BASE_SIZES:?}" "${BASE_CARD:?}" "${BASE_SCHEDULE:?}" "${BASE_MPP:?}"
out="${OUT:-out}"
card=現在の天気ウィジェットの気温を大きく表示
schedule=画面点灯中に現在の天気を10分ごとに更新
sizes=現在の天気ウィジェットの文字崩れを補正
others=(天気ホームの不要な欄を非表示 時間別予報と週間予報を開いた状態で表示)
java -m jdk.compiler/com.sun.tools.javac.Main -cp "$MORPHE_CLI" -d scripts scripts/{CheckMethods,VerifyApkSignature,VerifyExtensionLinks,VerifyClockSite}.java
run() { python3 scripts/run_patch.py "$MORPHE_CLI" "$@"; }
run "$out/Yahoo_Weather_Live_Card_11.39.0_v1.0.5.mpp" "$INPUT_BASE" "$out/applied-single" "$card"
run "$out/Hiro_Morphe_Patches_v1.0.449.mpp" "$INPUT_SPLITS" "$out/applied-splits" "$sizes" "${others[@]}" "$schedule" "$card"
run "$out/Yahoo_Weather_Screen_Refresh_11.39.0_v1.0.2.mpp" "$INPUT_BASE" "$out/applied-schedule" "$schedule"
run "$out/Yahoo_Weather_Widget_11.39.0_v1.0.2.mpp" "$INPUT_BASE" "$out/applied-sizes" "$sizes"
if [[ -z "${PREVIOUS_CARD:-}" ]]; then
    run "$BASE_CARD" "$INPUT_BASE" "$out/control-card" "$card"
    PREVIOUS_CARD="$out/control-card/methods.tsv"
fi
if [[ -z "${PREVIOUS_ALL:-}" ]]; then
    run "$BASE_MPP" "$INPUT_SPLITS" "$out/control-all" "$sizes" "${others[@]}" "$schedule" "$card"
    PREVIOUS_ALL="$out/control-all/methods.tsv"
fi
if [[ -z "${PREVIOUS_SCHEDULE:-}" ]]; then
    run "$BASE_SCHEDULE" "$INPUT_BASE" "$out/control-schedule" "$schedule"
    PREVIOUS_SCHEDULE="$out/control-schedule/methods.tsv"
fi
if [[ -z "${PREVIOUS_SIZES:-}" ]]; then
    run "$BASE_SIZES" "$INPUT_BASE" "$out/control-sizes" "$sizes"
    PREVIOUS_SIZES="$out/control-sizes/methods.tsv"
fi
python3 scripts/check_scope.py "$out" "$PREVIOUS_CARD" "$PREVIOUS_SCHEDULE" "$PREVIOUS_SIZES" "$PREVIOUS_ALL"

for applied in single splits; do
    java -Xmx160m -XX:+UseSerialGC -cp "$MORPHE_CLI:scripts" VerifyClockSite "$INPUT_BASE" "$out/applied-$applied/patched.apk"
done

for pack in single schedule sizes; do
    case "$pack" in
        single) extension=yahoo_live_weather_card;;
        schedule) extension=yahoo_screen_refresh;;
        sizes) extension=yahoo_weather;;
    esac
    for applied in "$pack" splits; do
        java -Xmx240m -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -cp "$MORPHE_CLI:scripts" VerifyExtensionLinks \
            "$INPUT_BASE" "$out/Hiro_Morphe_Patches_v1.0.449.mpp" "$out/applied-$applied/patched.apk" "extensions/$extension.mpe" > "$out/abi-$extension-$applied.log"
        tail -1 "$out/abi-$extension-$applied.log"
    done
done
