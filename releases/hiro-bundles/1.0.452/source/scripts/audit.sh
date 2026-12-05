#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${MORPHE_CLI:?}" "${INPUT_BASE:?}" "${INPUT_SPLITS:?}" "${BASE_MPP:?}"
out="${OUT:-out}"
card=現在の天気ウィジェットの気温を大きく表示
schedule=画面点灯中に現在の天気を10分ごとに更新
sizes=現在の天気ウィジェットの文字崩れを補正
others=(天気ホームの不要な欄を非表示 時間別予報と週間予報を開いた状態で表示)
java -m jdk.compiler/com.sun.tools.javac.Main -cp "$MORPHE_CLI" -d scripts scripts/{CheckMethods,VerifyApkSignature,VerifyExtensionLinks,VerifyClockSite}.java
run() { python3 scripts/run_patch.py "$MORPHE_CLI" "$@"; }
bundle="$out/Hiro_Morphe_Patches_v${RELEASE_VERSION:-1.0.452}.mpp"
run "$bundle" "$INPUT_BASE" "$out/applied-single" "$card"
run "$bundle" "$INPUT_SPLITS" "$out/applied-splits" "$sizes" "${others[@]}" "$schedule" "$card"
run "$bundle" "$INPUT_BASE" "$out/applied-schedule" "$schedule"
run "$bundle" "$INPUT_BASE" "$out/applied-sizes" "$sizes"
if [[ -z "${PREVIOUS_CARD:-}" ]]; then
    run "$BASE_MPP" "$INPUT_BASE" "$out/control-card" "$card"
    PREVIOUS_CARD="$out/control-card/methods.tsv"
fi
if [[ -z "${PREVIOUS_ALL:-}" ]]; then
    run "$BASE_MPP" "$INPUT_SPLITS" "$out/control-all" "$sizes" "${others[@]}" "$schedule" "$card"
    PREVIOUS_ALL="$out/control-all/methods.tsv"
fi
if [[ -z "${PREVIOUS_SCHEDULE:-}" ]]; then
    run "$BASE_MPP" "$INPUT_BASE" "$out/control-schedule" "$schedule"
    PREVIOUS_SCHEDULE="$out/control-schedule/methods.tsv"
fi
if [[ -z "${PREVIOUS_SIZES:-}" ]]; then
    run "$BASE_MPP" "$INPUT_BASE" "$out/control-sizes" "$sizes"
    PREVIOUS_SIZES="$out/control-sizes/methods.tsv"
fi
python3 scripts/check_scope.py "$out" "$PREVIOUS_CARD" "$PREVIOUS_SCHEDULE" "$PREVIOUS_SIZES" "$PREVIOUS_ALL"

java -m jdk.compiler/com.sun.tools.javac.Main -cp "$MORPHE_CLI" -d scripts qa/data/Scan.java
python3 scripts/check_shared_hooks.py "$MORPHE_CLI:scripts" "$(dirname "$PREVIOUS_CARD")/patched.apk" "$out/applied-single/patched.apk"
python3 scripts/check_shared_hooks.py "$MORPHE_CLI:scripts" "$(dirname "$PREVIOUS_ALL")/patched.apk" "$out/applied-splits/patched.apk"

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
            "$INPUT_BASE" "$bundle" "$out/applied-$applied/patched.apk" "extensions/$extension.mpe" > "$out/abi-$extension-$applied.log"
        tail -1 "$out/abi-$extension-$applied.log"
    done
done

# In addition to instructions and resources, compare field defaults, annotations and
# catch tables across the installed DEX files. Keep any changes within the audited owners.
java -m jdk.compiler/com.sun.tools.javac.Main -cp "$MORPHE_CLI" -d scripts scripts/CheckDeclarations.java
for apk_dir in "$(dirname "$PREVIOUS_ALL")" "$out/applied-splits"; do
    java -XX:-UsePerfData -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -Xmx210m -cp "$MORPHE_CLI:scripts" CheckDeclarations \
        "$apk_dir/patched.apk" > "$apk_dir/declarations.tsv"
done
python3 scripts/check_declarations.py "$(dirname "$PREVIOUS_ALL")/declarations.tsv" "$out/applied-splits/declarations.tsv"
