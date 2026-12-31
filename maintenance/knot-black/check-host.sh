#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
m="Hiro_Morphe_Patches_v$(cat version).mpp"
export JAVA_TOOL_OPTIONS="-XX:-UsePerfData -XX:ActiveProcessorCount=2 -Xmx540m"
java -cp bin:morphe.jar CheckDefault "$m" |tee qa/defaults.txt
java -cp bin:morphe.jar CheckDex host "$m" old.mpp|tee qa/android-host.log
# Run the unchanged Android patch definitions through dex2jar for a second catalog check and optional CLI smoke test.
java -cp "d2j/*" com.googlecode.dex2jar.tools.Dex2jarCmd -f -o qa/android-host.jar qa/android-host.dex
# dex2jar omits JVM stack map frames. Recreate them only in this temporary verification jar.
java com.sun.tools.javac.Main -proc:none -cp d2j/asm-9.5.jar -d bin verify/Frames.java
java -cp 'bin:d2j/*:morphe.jar:qa/android-host.jar:old.mpp' Frames qa/android-host.jar qa/host-with-frames.jar
python3 - "$m" <<'PY'
from zipfile import ZipFile,ZIP_DEFLATED
import sys
p='app/hiro/knot/patches/PureBlackPatch'
with ZipFile(sys.argv[1]) as src,ZipFile('qa/host-with-frames.jar') as d,ZipFile('qa/roundtrip.mpp','w',compression=ZIP_DEFLATED) as out:
 assert p+'.class' in d.namelist()
 for n in src.namelist():
  if not n.startswith(p):out.writestr(n,src.read(n))
 for n in d.namelist():
  if n.startswith(p) and n.endswith('.class'):out.writestr(n,d.read(n))
PY
java -Xverify:all -cp bin:morphe.jar BundleCatalog qa/roundtrip.mpp > qa/dex-roundtrip.tsv
cmp qa/catalog.tsv qa/dex-roundtrip.tsv
java -Xverify:all -cp bin:morphe.jar CheckDefault qa/roundtrip.mpp
