#!/usr/bin/env bash
# Shared helpers for the dev scripts. Sourced, not run.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
if [[ -t 1 && -z "${NO_COLOR:-}" ]]; then
  B=$'\e[1m'; D=$'\e[2m'; R=$'\e[31m'; G=$'\e[32m'; Y=$'\e[33m'; C=$'\e[34m'; N=$'\e[0m'
else
  B=; D=; R=; G=; Y=; C=; N=
fi
export B D R G Y C N
REPO="Lin8x/FluidTV-Launcher"
IMAGE="ghcr.io/lin8x/fluidtv-launcher"
APP_ID="io.github.lin8x.fluidtv"
GO_IMAGE="golang:1.27-alpine"
export REPO IMAGE APP_ID GO_IMAGE
step() { echo "${C}›${N} ${B}$*${N}"; }
ok()   { echo "${G}✓${N} $*"; }
warn() { echo "${Y}•${N} $*"; }
die()  { echo "${R}✗${N} $*" >&2; exit 1; }
run()  { echo "${D}\$ $*${N}"; "$@"; }
have() { command -v "$1" >/dev/null 2>&1; }
# Prints the comment block at the top of the calling script (its usage text).
usage() { awk 'NR == 1 { next } !/^#/ { exit } { sub(/^# ?/, ""); print }' "$0"; }
# The one version: the VERSION file. scripts/version.sh changes it.
version() { tr -d ' \n' <VERSION; }
# The Android SDK: ANDROID_HOME, ANDROID_SDK_ROOT, local.properties, then ~/Android/Sdk.
sdk_dir() {
  local d="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
  [[ -z "$d" && -f local.properties ]] && d="$(sed -n 's/^sdk\.dir=//p' local.properties)"
  [[ -z "$d" ]] && d="$HOME/Android/Sdk"
  echo "$d"
}
build_tool() { local d; d="$(sdk_dir)"; ls -d "$d"/build-tools/*/ 2>/dev/null | sort -V | tail -1 | sed "s#/\$#/$1#"; }
adb_bin() { if have adb; then command -v adb; else echo "$(sdk_dir)/platform-tools/adb"; fi; }

# adb_device [ADDRESS]: the one device a script talks to, printed as its adb name (scripts then pass
# -s with it on every call, so "more than one device/emulator" can't happen). An ADDRESS (or "-")
# from the command line, else ANDROID_SERIAL / FLUIDTV_ADB_SERIAL, else the only device connected;
# with several it asks, numbered with model names (emulators last, picked only if alone).
adb_device() {
  local adb a="${1:-}" devs=() tvs=() emus=() d i n
  adb="$(adb_bin)"; [[ -x "$adb" ]] || die "adb not found; run ./scripts/setup.sh"
  if [[ -n "$a" && "$a" != - ]]; then
    [[ "$a" == *:* ]] || a="$a:5555"
    "$adb" connect "$a" >/dev/null 2>&1 || true
    echo "$a"; return
  fi
  if [[ -n "${ANDROID_SERIAL:-${FLUIDTV_ADB_SERIAL:-}}" ]]; then echo "${ANDROID_SERIAL:-$FLUIDTV_ADB_SERIAL}"; return; fi
  while IFS= read -r d; do [[ -n "$d" ]] && devs+=("$d"); done < <("$adb" devices | awk 'NR > 1 && $2 == "device" {print $1}')
  for d in "${devs[@]}"; do if [[ "$d" == emulator-* ]]; then emus+=("$d"); else tvs+=("$d"); fi; done
  devs=("${tvs[@]}" "${emus[@]}")
  (( ${#devs[@]} )) || die "No device connected. Connect one: adb connect <TV address>:5555, or ./scripts/emulator.sh"
  (( ${#devs[@]} == 1 )) && { echo "${devs[0]}"; return; }
  echo "More than one device is connected:" >&2
  for i in "${!devs[@]}"; do echo "  $((i + 1)). $("$adb" -s "${devs[$i]}" shell getprop ro.product.model 2>/dev/null | tr -d '\r') (${devs[$i]})" >&2; done
  read -r -p "Which one? [1-${#devs[@]}] " n </dev/tty || true
  [[ "$n" =~ ^[0-9]+$ ]] && (( n >= 1 && n <= ${#devs[@]} )) || die "That isn't one of the numbers (or set ANDROID_SERIAL)."
  echo "${devs[$((n - 1))]}"
}
# Go runs from the machine if installed, otherwise in the official Go container (needs Docker).
go_run() {
  if have go; then (cd server && "$@"); return; fi
  have docker || die "Needs Go or Docker for the server. Run ./scripts/setup.sh."
  docker run --rm -u "$(id -u):$(id -g)" -e HOME=/tmp -e GOCACHE=/tmp/go-cache -e GOMODCACHE=/tmp/go-mod \
    -v "$ROOT/server:/src" -v fluidtv-go-cache:/tmp -w /src "$GO_IMAGE" "$@"
}

# The maintainer's signing passphrase (Lin8x standard): LIN8X_SIGNING_PASSPHRASE, or the file
# ~/.config/lin8x/signing-passphrase (mode 600). It is only ever handed over on a file descriptor,
# never printed, logged or put on a command line.
PASS_FILE="${LIN8X_SIGNING_PASSPHRASE_FILE:-$HOME/.config/lin8x/signing-passphrase}"
have_passphrase() { [[ -n "${LIN8X_SIGNING_PASSPHRASE:-}" || -r "$PASS_FILE" ]]; }
# Runs "$@" with the passphrase readable on file descriptor 3 (for gpg --passphrase-fd 3).
with_passphrase() {
  if [[ -n "${LIN8X_SIGNING_PASSPHRASE:-}" ]]; then "$@" 3< <(printf '%s' "$LIN8X_SIGNING_PASSPHRASE")
  else "$@" 3<"$PASS_FILE"; fi
}
