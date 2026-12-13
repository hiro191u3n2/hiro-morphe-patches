#!/usr/bin/env bash
# Usage: extensions.sh <previous.mpp> <tools> <repository root>
set -euo pipefail
base=$(realpath "$1")
tools=$(realpath "$2")
repo=$(realpath "$3")
cd "$(dirname "$0")"
dest=$PWD/extensions
mkdir -p "$dest"
bash back/build-runtime.sh "$repo/releases/tiktok4743backfix/src/oneback" "$tools" "$dest"
bash japanese/build.sh "$base" "$tools" "$dest/hiro_tiktok_japanese4813.mpe"
( cd shared; bash build.sh "$tools" )
cp shared/extensions/hiro_tiktok_link_direct4813.mpe "$dest/"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp"/{classes,dex}
javac -J-Djava.home="$JAVA_HOME" --release 8 -encoding UTF-8 -proc:none -cp "$tools/android.jar" -d "$tmp/classes" scroll/runtime/FeedPosition.java
java -Xmx240m -cp "$tools/r8.jar" com.android.tools.r8.D8 --min-api 23 --lib "$JAVA_HOME" --lib "$tools/android.jar" --output "$tmp/dex" "$tmp/classes/app/hiro/tiktokfeed4813/runtime/"*.class
cp "$tmp/dex/classes.dex" "$dest/hiro_tiktok4813_feed_position.mpe"
sha256sum -c extensions.sha256
