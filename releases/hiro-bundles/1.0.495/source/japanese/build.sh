#!/usr/bin/env bash
set -eu -o pipefail
base=$(realpath "$1")
tools=$(realpath "$2")
out=$(realpath -m "$3")
mkdir -p "$(dirname "$out")"
cd "$(dirname "$0")"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
unzip -p "$base" extensions/hiro_tiktok_japanese.mpe > "$tmp/ja.dex"
echo "b3631caa5b7b9682594bf9f9aa5a1c7af0a9be4e61255076641ae925b59294de  $tmp/ja.dex" | sha256sum --check -
mkdir -p "$tmp"/{classes,dex,stub}
javac -encoding UTF-8 -proc:none -source 11 -target 11 -Xlint:-options -d "$tmp/stub" stub/JapaneseTranslations.java
javac -encoding UTF-8 -proc:none -source 11 -target 11 -Xlint:-options -cp "$tmp/stub" -d "$tmp/classes" Japanese4813.java
java -Xmx250m -cp "$tools/r8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$tools/android.jar" --output "$tmp/dex" "$tmp/ja.dex" "$tmp/classes/app/hiro/tiktokjapanese/runtime/"*.class
test ! -e "$tmp/dex/classes2.dex"
cp "$tmp/dex/classes.dex" "$out"
