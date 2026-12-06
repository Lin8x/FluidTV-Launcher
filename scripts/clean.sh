#!/usr/bin/env bash
# Removes build output.
#
#   ./scripts/clean.sh          app/build, build, dist, server binaries
#   ./scripts/clean.sh --all    also Gradle's project cache (.gradle, .kotlin) and the Go cache volume
. "$(dirname "$0")/_lib.sh"
case "${1:-}" in -h|--help) usage; exit 0 ;; esac
run rm -rf app/build build dist server/fluidtv-server server/fluidtv-server-linux-*
if [[ "${1:-}" == --all ]]; then
  run rm -rf .gradle .kotlin
  have docker && docker volume rm fluidtv-go-cache >/dev/null 2>&1 || true
fi
ok "Clean"
