#!/usr/bin/env bash
# Run from the repository root, after assembleRelease.
set -euo pipefail
umask 077

: "${FLAUNCHER_KEYSTORE:?Set FLAUNCHER_KEYSTORE to the private release keystore path}"
: "${FLAUNCHER_KEY_ALIAS:?Missing release alias}"
: "${FLAUNCHER_STORE_PASSWORD:?Missing keystore password}"
export FLAUNCHER_KEY_PASSWORD="${FLAUNCHER_KEY_PASSWORD:-$FLAUNCHER_STORE_PASSWORD}"

unsigned=app/build/outputs/apk/release/app-release-unsigned.apk
signer="${APKSIGNER:-${ANDROID_HOME:-}/build-tools/35.0.0/apksigner}"
if [[ ! -x "$signer" ]]; then
    echo "Set APKSIGNER to the path to Android SDK apksigner." >&2
    exit 1
fi

# Publish the final filename only after verification succeeds.
mkdir -p dist
work=$(mktemp -d dist/.signing.XXXXXXXX)
trap 'rm -rf -- "$work"' EXIT
"$signer" sign --ks "$FLAUNCHER_KEYSTORE" --ks-key-alias "$FLAUNCHER_KEY_ALIAS" \
    --ks-pass env:FLAUNCHER_STORE_PASSWORD --key-pass env:FLAUNCHER_KEY_PASSWORD \
    --out "$work/flauncher.apk" "$unsigned"
"$signer" verify --verbose --print-certs "$work/flauncher.apk"
mv "$work/flauncher.apk" dist/flauncher.apk
