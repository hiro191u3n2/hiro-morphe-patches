#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
: "${MORPHE_CLI:?Absolute path to the Morphe CLI jar}" "${MPP:?Absolute path to the candidate bundle}"
: "${INPUT_BASE:?Original Yahoo! Weather base APK}" "${INPUT_SPLITS:?Original split archive}"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir "$work/scripts"
cd "$work"
java -Xmx200m -XX:+UseSerialGC -m jdk.compiler/com.sun.tools.javac.Main -cp "$MORPHE_CLI" -d scripts \
    "$root"/scripts/{VerifyApkSignature,CheckMethods,VerifyExtensionLinks}.java "$root/qa/schedule/VerifyLiveSchedule.java" "$root/qa/Scan.java"
export SCAN_CP="$MORPHE_CLI:$work/scripts"
schedule=画面点灯中に現在の天気を10分ごとに更新
for kind in base splits; do
    input="$INPUT_BASE"
    choices=("$schedule")
    if [[ "$kind" == splits ]]; then
        input="$INPUT_SPLITS"
        choices+=(現在の天気ウィジェットの気温を大きく表示 現在の天気ウィジェットの文字崩れを補正 天気ホームの不要な欄を非表示 時間別予報と週間予報を開いた状態で表示)
    fi
    python3 "$root/scripts/run_patch.py" "$MORPHE_CLI" "$MPP" "$input" "$work/$kind" "${choices[@]}"
    java -Xmx230m -XX:+UseSerialGC -cp "$MORPHE_CLI:scripts" VerifyLiveSchedule "$INPUT_BASE" "$MPP" "$work/$kind/patched.apk"
    java -Xmx230m -XX:+UseSerialGC -cp "$MORPHE_CLI:scripts" VerifyExtensionLinks "$INPUT_BASE" "$MPP" "$work/$kind/patched.apk" extensions/yahoo_screen_refresh.mpe
    python3 "$root/qa/offline/verify-offline-dex.py" "$work/$kind/patched.apk"
    python3 "$root/qa/status/verify-status-dex.py" "$work/$kind/patched.apk"
done
