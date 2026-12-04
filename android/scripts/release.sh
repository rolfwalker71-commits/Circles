#!/bin/sh
# Publishes a GitHub release with the signed APK and icon.png (both are always attached).
# Commit and push first; the release is tagged on the current commit.
#   sh android/scripts/release.sh               → uses versionCode from app/build.gradle.kts
#   sh android/scripts/release.sh 2026120502    → sets versionCode first (commit that change before)
set -e
cd "$(dirname "$0")/.."
REPO=rolfwalker71-commits/Circles

sh scripts/build-apk.sh "$@"
NAME=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
CODE=$(sed -n 's/.*versionCode = \([0-9]*\).*/\1/p' app/build.gradle.kts)
APK="../apk/circle-$NAME-$CODE.apk"
WATCH="../apk/circle-uhr-$NAME-$CODE.apk"
swift scripts/make-icon.swift ../apk/icon.png

[ -z "$(git status --porcelain)" ] || { echo "Es gibt nicht committete Änderungen."; exit 1; }
git fetch -q origin main
HEAD=$(git rev-parse HEAD)
[ "$HEAD" = "$(git rev-parse origin/main)" ] || { echo "Zuerst pushen: HEAD ist nicht origin/main."; exit 1; }

# The tag deliberately does not start with "v": that would also trigger the server image workflow.
gh release create "app-$NAME-$CODE" "$APK" "$WATCH" ../apk/icon.png -R "$REPO" --target "$HEAD" \
  --title "Circle $NAME ($CODE)" --notes "Android-App $NAME, Build $CODE. circle-uhr-*.apk ist die App für die Galaxy Watch (noch auf keiner Uhr erprobt)." --latest
