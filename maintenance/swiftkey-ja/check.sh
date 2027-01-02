set -eu
cd "$1"/original/hiro/swiftkey
sed -n '/^\.method .* finish(/,/^\.end method/p' Panel263.smali | grep -vE '^\s*(\.line|\.local|\.end local|\.restart|$)'
for f in RankLex Flow263 Shared263 Extend266 Menu262 Boost268 Recover262 Keys259 PersonalChoices\$Profile; do echo "$f"; grep -E '^\.(method|field)' "$f.smali" | cut -c1-180; done
