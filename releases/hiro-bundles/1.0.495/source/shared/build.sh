#!/bin/bash
set -euo pipefail
tools=$1
mkdir -p build/patch build/runtime build/ext extensions
javac -source 11 -target 11 -encoding UTF-8 -proc:none -cp "$tools/desktop.jar" -d build/patch ../patch/{FastRoutePatch,SharedBackPatch,SharedIntentPatch,SharedTransitionPatch,TikTokLinkDirectPatch}.java
javac -source 8 -target 8 -encoding UTF-8 -proc:none -cp "$tools/android.jar" -d build/runtime runtime/*.java
java -Xmx300m -cp "$tools/r8.jar" com.android.tools.r8.D8 --min-api 23 --lib "$tools/android.jar" --output build/ext build/runtime/app/hiro/tiktoklink/runtime/*.class
cp build/ext/classes.dex extensions/hiro_tiktok_link_direct4813.mpe
