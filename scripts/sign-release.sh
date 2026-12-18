#!/usr/bin/env bash
# Run from the repository root, after assembleRelease.
set -euo pipefail
umask 077

: "${YAUNCHER_KEYSTORE:?Set YAUNCHER_KEYSTORE to the private release keystore path}"
: "${YAUNCHER_KEY_ALIAS:?Missing release alias}"
: "${YAUNCHER_STORE_PASSWORD:?Missing keystore password}"
export YAUNCHER_KEY_PASSWORD="${YAUNCHER_KEY_PASSWORD:-$YAUNCHER_STORE_PASSWORD}"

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
"$signer" sign --ks "$YAUNCHER_KEYSTORE" --ks-key-alias "$YAUNCHER_KEY_ALIAS" \
    --ks-pass env:YAUNCHER_STORE_PASSWORD --key-pass env:YAUNCHER_KEY_PASSWORD \
    --out "$work/yauncher.apk" "$unsigned"
"$signer" verify --verbose --print-certs "$work/yauncher.apk"
mv "$work/yauncher.apk" dist/yauncher.apk
