#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_TOOL_OPTIONS="-XX:-UsePerfData -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -Xmx320m -Djava.net.preferIPv4Stack=true"
sha256sum -c inputs.sha256
bash check-host.sh
java -cp bin:morphe.jar Targets old.mpp >qa/before.tsv
java -cp bin:morphe.jar Targets "Hiro_Morphe_Patches_v$(cat version).mpp" >qa/after.tsv
cmp qa/before.tsv qa/after.tsv
python3 matrix.py
