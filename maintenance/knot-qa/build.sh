#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_TOOL_OPTIONS="-XX:-UsePerfData -XX:ActiveProcessorCount=2 -Xmx1600m"
bt="$BT"
aj=android.jar
mkdir -p apiClasses compiled out bin runtimeDex dex qa
javac11() { java com.sun.tools.javac.Main -proc:none -g:none -source 11 -target 11 -encoding UTF-8 "$@"; }
javac11 -d apiClasses $(find api -name '*.java')
javac11 -cp "knot.jar:apiClasses:$aj:deps/call_audio.jar:deps/fixed_talk_order.jar:deps/end_call_shortcut.jar" -d compiled $(find runtime extra stock/runtime -name '*.java')
javac11 -cp "compiled:knot.jar:apiClasses:$aj:deps/call_audio.jar:deps/fixed_talk_order.jar:deps/end_call_shortcut.jar" -d probe-bin probe/*.java

java com.sun.tools.javac.Main -proc:none -cp morphe.jar -d bin tools/*.java
emit() {
  local out="runtimeDex/$1" pattern="$2"
  mkdir -p "$out"
  mapfile -t inputs < <(find compiled -name '*.class' | grep -E "/($pattern)(\\$.*)?\\.class$" | sort)
  test "${#inputs[@]}" -gt 0
  "$bt/d8" --min-api 26 --release --lib "$aj" --classpath knot.jar --classpath apiClasses --classpath compiled --classpath deps/call_audio.jar --classpath deps/end_call_shortcut.jar --classpath deps/fixed_talk_order.jar --output "$out" "${inputs[@]}"
  "$bt/dexdump" -c "$out/classes.dex"
}
emit chat_rows 'ChatRows'
emit chat_dots 'ChatDots|DotRows|DotStore'
emit contact_marks 'CalendarHint|MarkRows|ContactMarks|MarkState'

bash host/compat/adapt.sh
"$bt/d8" --min-api 26 --release --lib android.jar --classpath morphe.jar --classpath raw --output classes340 $(find migrated -name '*.class' |sort)
java -cp bin:morphe.jar Merge raw/classes.dex classes340/classes.dex android340.dex
"$bt/dexdump" -c android340.dex

python3 pack.py
m="Hiro_Morphe_Patches_v$(cat version).mpp"
java -Xverify:all -cp bin:morphe.jar BundleCatalog "$m" > qa/new.tsv
unzip -p "$m" META-INF/hiro-publication/manager-catalog.tsv | cmp - qa/new.tsv
zstd -q -f -12 --long=26 --patch-from=old.mpp "$m" -o delta.zst
zstd -q -d --long=26 --patch-from=old.mpp delta.zst -c | cmp - "$m"
