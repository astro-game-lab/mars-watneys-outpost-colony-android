#!/usr/bin/env bash
# Package a release candidate with an explicitly supplied project signing identity.
# Keys/passwords are never stored in source or printed by this script.
set -euo pipefail
: "${COLONY_KEYSTORE_PATH:?Supply the owner-approved keystore path outside the checkout}"
: "${COLONY_KEYSTORE_PASSWORD:?Supply through a protected environment variable}"
: "${COLONY_KEY_ALIAS:?Supply the key alias}"
: "${COLONY_KEY_PASSWORD:?Supply through a protected environment variable}"
: "${ANDROID_HOME:?Set ANDROID_HOME}"
: "${COLONY_RC_VERSION:?Set the qualified versionName, e.g. 1.0.0-rc.1}"
root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"
[[ "$COLONY_RC_VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+-rc\.[0-9]+$ ]]
case "$(realpath "$COLONY_KEYSTORE_PATH")" in "$root"/*) echo "Keystore must be outside checkout" >&2; exit 1;; esac
test -f "$COLONY_KEYSTORE_PATH"
./gradlew --no-daemon :app:assembleRelease
tools="$ANDROID_HOME/build-tools/35.0.0"
mkdir -p release
unsigned="app/build/outputs/apk/release/app-release-unsigned.apk"
[[ -f "$unsigned" ]]
"$tools/aapt" dump badging "$unsigned" | grep -F "versionName='$COLONY_RC_VERSION'"
"$tools/zipalign" -P 16 -f 4 "$unsigned" "release/colony-$COLONY_RC_VERSION-aligned.apk"
"$tools/apksigner" sign --ks "$COLONY_KEYSTORE_PATH" --ks-key-alias "$COLONY_KEY_ALIAS" --ks-pass env:COLONY_KEYSTORE_PASSWORD --key-pass env:COLONY_KEY_PASSWORD --out "release/colony-$COLONY_RC_VERSION.apk" "release/colony-$COLONY_RC_VERSION-aligned.apk"
rm "release/colony-$COLONY_RC_VERSION-aligned.apk"
"$tools/apksigner" verify --verbose --print-certs "release/colony-$COLONY_RC_VERSION.apk" > "release/colony-$COLONY_RC_VERSION-signature.txt"
"$tools/zipalign" -c -P 16 4 "release/colony-$COLONY_RC_VERSION.apk"
(cd release && sha256sum "colony-$COLONY_RC_VERSION.apk" > SHA256SUMS)
unset COLONY_KEYSTORE_PASSWORD COLONY_KEY_PASSWORD
