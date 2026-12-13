#!/usr/bin/env bash
set -euo pipefail
mpp=$(realpath "$1")
desktop=$(realpath "$2")
apk=$(realpath "$3")
here=$(realpath "$(dirname "$0")")
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cd "$tmp"
echo "4836d67b9e7debea0fe4e760fbbb17e49059311eec3578ad05cb1984dd064a10  $apk" | sha256sum -c -
cp="$tmp:$desktop:$mpp"
javac -encoding UTF-8 -proc:none -cp "$cp" -d . "$here"/*.java
for test in LegacyProbe PrivacyProbe PrivacyDexProbe app.hiro.tiktok4813.patches.PlaceholderProbe; do
    java -Xmx690m -cp "$cp" "$test" "$apk"
done
