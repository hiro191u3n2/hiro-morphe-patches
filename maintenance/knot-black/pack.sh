#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_TOOL_OPTIONS="-XX:-UsePerfData -XX:ActiveProcessorCount=2 -Xmx540m"
m="Hiro_Morphe_Patches_v$(cat version).mpp"
python3 pack.py |tee qa/zip.log
java -Xverify:all -cp bin:morphe.jar BundleCatalog "$m" > qa/catalog.tsv
unzip -p "$m" META-INF/hiro-publication/manager-catalog.tsv | cmp - qa/catalog.tsv
java -cp bin:morphe.jar:android.jar LinkTest old.mpp "$m" | tee qa/host.links
grep -q 'unresolved=0$' qa/host.links
python3 bundle_badges.py outgoing/manager-android-catalog.tsv outgoing/manager-changes.tsv |tee outgoing/badges.md
zstd -q -f -12 --long=26 --patch-from=old.mpp "$m" -o delta.zst
zstd -q -d --long=26 --patch-from=old.mpp delta.zst -c | cmp - "$m"
