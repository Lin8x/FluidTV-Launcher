#!/usr/bin/env bash
# Checks that a downloaded file is an official FluidTV release.
#
#   ./scripts/verify.sh FluidTV-arm64-v8a.apk                 a file from the latest release
#   ./scripts/verify.sh FluidTV-arm64-v8a.apk --version 0.2.0 a file from a given release
#   ./scripts/verify.sh --image ghcr.io/lin8x/fluidtv-launcher:0.2.0
#
# 1. downloads SHA256SUMS and SHA256SUMS.asc and checks the signature against the official release
#    key (docs/release-key.asc, fingerprint in docs/release-key.fingerprint);
# 2. checks the file's SHA-256 against SHA256SUMS;
# 3. for an APK, apksigner verify --print-certs, compared with docs/android-signing-certificate.sha256;
# 4. --image checks the container's cosign signature from the release workflow.
# Works without cloning: curl -fsSL <raw url of this file> | bash -s -- <file>
set -euo pipefail
REPO="Lin8x/FluidTV-Launcher"; RAW="https://raw.githubusercontent.com/$REPO/main"
ok() { printf '\033[32m✓\033[0m %s\n' "$*"; }
die() { printf '\033[31m✗\033[0m %s\n' "$*" >&2; exit 1; }
file=""; version=""; image=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    --version) version="${2:?}"; shift 2 ;; --image) image="${2:?}"; shift 2 ;;
    -h|--help) sed -n '2,15p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;; *) file="$1"; shift ;;
  esac
done
if [[ -n "$image" ]]; then
  command -v cosign >/dev/null || die "Install cosign: https://docs.sigstore.dev/cosign/system_config/installation/"
  cosign verify "$image" --certificate-identity-regexp "^https://github.com/$REPO/.github/workflows/release.yml@refs/tags/v" \
    --certificate-oidc-issuer https://token.actions.githubusercontent.com >/dev/null
  ok "$image was built and signed by FluidTV's release workflow"; exit 0
fi
[[ -n "$file" && -f "$file" ]] || die "Usage: verify.sh <file> [--version x.y.z] | --image <ref>"
command -v gpg >/dev/null || die "Install GnuPG (gpg) first."
FPR="${FLUIDTV_FINGERPRINT:-$(curl -fsSL "$RAW/docs/release-key.fingerprint" 2>/dev/null | tr -d ' \n' || true)}"
[[ "$FPR" =~ ^[0-9A-F]{40}$ ]] || die "No official release key is published yet, so nothing can be verified."
base="https://github.com/$REPO/releases/latest/download"; [[ -n "$version" ]] && base="https://github.com/$REPO/releases/download/v${version#v}"
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
export GNUPGHOME="$tmp/gnupg"; mkdir -m 700 "$GNUPGHOME"
curl -fsSL "$RAW/docs/release-key.asc" -o "$tmp/key.asc"
curl -fsSL "$base/SHA256SUMS" -o "$tmp/SHA256SUMS"; curl -fsSL "$base/SHA256SUMS.asc" -o "$tmp/SHA256SUMS.asc"
gpg --quiet --import "$tmp/key.asc" 2>/dev/null
got="$(gpg --with-colons --status-fd 1 --verify "$tmp/SHA256SUMS.asc" "$tmp/SHA256SUMS" 2>/dev/null | awk '/VALIDSIG/ {print $NF; exit}')"
[[ "$got" == "$FPR" ]] || die "SHA256SUMS is not signed by the official key ($FPR)."
ok "SHA256SUMS is signed by the official FluidTV key $FPR"
name="$(basename "$file")"; want="$(awk -v n="$name" '$2 == n || $2 == "*"n {print $1}' "$tmp/SHA256SUMS")"
[[ -n "$want" ]] || die "$name is not part of this release. Pass --version if it is from an older one."
if command -v sha256sum >/dev/null; then have="$(sha256sum "$file" | cut -d' ' -f1)"; else have="$(shasum -a 256 "$file" | cut -d' ' -f1)"; fi
[[ "$have" == "$want" ]] || die "$name does NOT match the official checksum. Don't install it."
ok "$name matches the official checksum"
if [[ "$name" == *.apk ]]; then
  signer="$(command -v apksigner || ls -d "${ANDROID_HOME:-$HOME/Android/Sdk}"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1 || true)"
  if [[ -x "$signer" ]]; then
    cert="$("$signer" verify --print-certs "$file" | awk -F': ' '/certificate SHA-256 digest/ {print $2; exit}' | tr -d ':' | tr 'a-f' 'A-F')"
    official="$(curl -fsSL "$RAW/docs/android-signing-certificate.sha256" 2>/dev/null | tr -d ': \n' | tr 'a-f' 'A-F' || true)"
    [[ -n "$cert" ]] || die "apksigner could not verify the APK's signature."
    [[ -z "$official" || "$cert" == "$official" ]] || die "The APK is signed with a different certificate ($cert)."
    ok "APK signature verifies (certificate SHA-256 $cert)"
  else printf '  apksigner not found; skipped the APK certificate check\n'; fi
fi
