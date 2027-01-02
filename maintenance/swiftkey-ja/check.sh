set -eu
base=$PWD
cd "$1"/original/hiro/swiftkey
for f in MorphLex Context261 Join223 Evidence259 Syntax234; do echo "$f"; grep -E '^\.(method|field)' "$f.smali" | cut -c1-180; done
for m in base step terminal exactRun surface; do sed -n "/^\.method .* $m(/,/^\.end method/p" Recover262.smali | grep -vE '^\s*(\.line|\.local|\.end local|\.restart|$)' | head -115; done
sed -n '/^\.method static valid(/,/^\.end method/p' Boost268.smali
python3 "$base/galaxy270/run.py" --self-test
python3 "$base/galaxy270/run.py" --build-only
