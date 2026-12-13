#!/usr/bin/env bash
# JDK 21. Run from the directory containing the release MPP.
# qa/test-back-metra.sh test original.apk
# qa/test-back-metra.sh output combined.apk
# qa/test-back-metra.sh stock-output oneback-only.apk
set -euo pipefail
qa=$(cd -- "$(dirname -- "$0")" && pwd)
cli=${MORPHE_CLI:-W/cli.jar}
metra=${METRA_MPP:-W/metra.mpp}
hiro=${HIRO_MPP:-Hiro_Morphe_Patches_v1.0.498.mpp}
mode=${1:-test}
apk=${2:-W/tiktok.apk}
for input in "$cli" "$metra" "$hiro" "$apk"; do
    if [[ ! -r "$input" ]]; then
        printf 'Missing input %s\n' "$input" >&2
        exit 1
    fi
done
classes=$(mktemp -d)
trap 'rm -rf -- "$classes"' EXIT
cp="$cli:$hiro:$metra"
javac -proc:none -cp "$cp" -d "$classes" "$qa/BackMetraAudit.java"
java -Xmx192m -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -cp "$classes:$cp" \
    app.hiro.oneback.patches.BackMetraAudit "$mode" "$apk"
