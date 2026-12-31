#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
sha256sum -c inputs.sha256
mkdir -p qa bin
bash make-stubs.sh
bash runtime.sh
./dexdump -c runtimeDex/classes.dex
java com.sun.tools.javac.Main -proc:none -encoding UTF-8 -cp "morphe.jar:d2j/asm-9.5.jar" -d bin tools/*.java verify/Frames.java
bash pack.sh
