#!/usr/bin/env bash
# The files every FluidTV release must have. The one list, shared by scripts/release.sh (which
# waits for them), scripts/status.sh (which checks the latest release has them) and the release
# workflow (.github/workflows/release.yml), which fails if any is missing.
#
#   source scripts/release-assets.sh; expected_assets; expected_signatures
#   ./scripts/release-assets.sh            print both lists
#
# Names carry no version, so .../releases/latest/download/<name> always works. Never rename one
# once released: the in-app updater and download links depend on it.
expected_assets() {
  printf '%s\n' \
    FluidTV-arm64-v8a.apk FluidTV-armeabi-v7a.apk FluidTV-x86_64.apk FluidTV-universal.apk \
    fluidtv-server-linux-amd64 fluidtv-server-linux-arm64 \
    latest.json
}
# Checksums and signatures, checked separately: a release with every file but no signature is
# not a finished release.
expected_signatures() {
  printf '%s\n' SHA256SUMS SHA256SUMS.asc release-key.asc
}

if [[ "${BASH_SOURCE[0]}" == "$0" ]]; then
  set -euo pipefail
  expected_assets
  expected_signatures
fi
