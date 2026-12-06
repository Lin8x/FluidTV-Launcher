#!/usr/bin/env bash
# Shows or sets the version. VERSION is the one source of truth: the Android app (versionName and
# versionCode), the server binary and the container image all read it.
#
#   ./scripts/version.sh            print it
#   ./scripts/version.sh 0.2.0      set it (x.y.z or x.y.z-beta.N)
. "$(dirname "$0")/_lib.sh"
case "${1:-}" in
  -h|--help) usage; exit 0 ;;
  "") version; echo ;;
  *) [[ "$1" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-beta\.[0-9]+)?$ ]] || die "Not a version: $1 (x.y.z or x.y.z-beta.N)"
     printf '%s\n' "$1" >VERSION; ok "Version is now $1" ;;
esac
