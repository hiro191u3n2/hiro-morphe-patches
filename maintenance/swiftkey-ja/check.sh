set -euo pipefail
cd "$1"
unzip -l base.mpp | grep 'swiftkey/'
cd original/hiro/swiftkey
ls | grep -vF '$' | cut -d. -f1 | xargs
for i in RankLex Decoder219 Shared263 Flow263 JapaneseAssist Menu262 Panel263; do echo ===$i; grep '^\.method' "$i.smali" | grep -v ' private ' | sed -E 's#L(hiro/swiftkey/|java/(lang|util)/)##g'; done
