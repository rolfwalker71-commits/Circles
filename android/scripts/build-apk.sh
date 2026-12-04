#!/bin/sh
# Builds the signed release APK into ../apk/.
#   sh scripts/build-apk.sh              → uses versionCode from app/build.gradle.kts
#   sh scripts/build-apk.sh 2026120502   → sets versionCode first
set -e
cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 21)}"

if [ -n "$1" ]; then
  sed -i '' "s/versionCode = [0-9]*/versionCode = $1/" app/build.gradle.kts
fi
[ -f keystore.properties ] || { echo "keystore.properties fehlt (Signierschlüssel)"; exit 1; }

./gradlew --console=plain -q testDebugUnitTest assembleRelease

NAME=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
CODE=$(sed -n 's/.*versionCode = \([0-9]*\).*/\1/p' app/build.gradle.kts)
mkdir -p ../apk
cp app/build/outputs/apk/release/app-release.apk "../apk/circle-$NAME-$CODE.apk"
echo "APK: $(cd ../apk && pwd)/circle-$NAME-$CODE.apk"
# The watch app: same package, version and signing key as the phone app.
cp wear/build/outputs/apk/release/wear-release.apk "../apk/circle-uhr-$NAME-$CODE.apk"
echo "Uhr: $(cd ../apk && pwd)/circle-uhr-$NAME-$CODE.apk"
