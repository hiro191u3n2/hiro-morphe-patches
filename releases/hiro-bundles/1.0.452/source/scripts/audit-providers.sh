#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${BASE_MPP:?}" "${MORPHE_CLI:?}"
out="${OUT:-out}"
mkdir -p "$out/provider-audit"
java -m jdk.compiler/com.sun.tools.javac.Main -cp "$MORPHE_CLI" -d scripts scripts/CheckMethods.java
for version in base new; do
    bundle="$BASE_MPP"
    if [[ "$version" == new ]]; then bundle="$out/Hiro_Morphe_Patches_v${RELEASE_VERSION:-1.0.452}.mpp"; fi
    unzip -p "$bundle" classes.dex > "$out/provider-audit/$version.dex"
    java -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -Xmx230m -cp "$MORPHE_CLI:scripts" CheckMethods "$out/provider-audit/$version.dex" "$out/provider-audit/$version.tsv"
done
python3 scripts/check_providers.py "$out/provider-audit/base.tsv" "$out/provider-audit/new.tsv"
