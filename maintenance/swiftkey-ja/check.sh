set -eu
base=$PWD
cd "$1"/original/hiro/swiftkey
for m in mask scan decode; do sed -n "/^\.method .* $m(/,/^\.end method/p" Recover262.smali | grep -vE '^\s*(\.line|\.local|\.end local|\.restart|$)' | head -90; done
cd "$1"
cat "$base"/{control,holdout,unseen}.tsv > development.tsv
time python3 "$base"/corpus270.py --sample 10000 --exclude development.tsv "$base"/confirm.tsv "$base"/blind.tsv

ls -lh train.* million.ref stats*.json
sha256sum train.* million.ref stats*.json
