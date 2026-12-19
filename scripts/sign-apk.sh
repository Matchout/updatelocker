#!/usr/bin/env bash
set -euo pipefail
umask 077
tmp=$(mktemp -d "$RUNNER_TEMP/updatelocker.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
"$RUNNER_TEMP/signing-env/bin/python" -I scripts/signing_identity.py "$tmp"
unset SIGNING_KEY
expected=$(sha256sum "$tmp/cert.der" | cut -d' ' -f1)
signer=$(find "$ANDROID_HOME/build-tools" -name apksigner -type f | sort -V | tail -1)
test -x "$signer"
"$signer" sign --key "$tmp/key.pk8" --cert "$tmp/cert.der" --out "$tmp/signed.apk" \
  app/build/outputs/apk/release/app-release-unsigned.apk
"$signer" verify --verbose --print-certs "$tmp/signed.apk" | tee "$tmp/certs.txt"
grep -Fiw "$expected" "$tmp/certs.txt" || { echo "::error::Certificate SHA-256 mismatch"; exit 1; }
if [[ "$GITHUB_EVENT_NAME" == workflow_dispatch ]]; then
  mv "$tmp/signed.apk" app-release.apk
fi
