#!/usr/bin/env bash
# Everything CI checks, in order: lint, tests (with the build smoke test).
#
#   ./scripts/check.sh
. "$(dirname "$0")/_lib.sh"
[[ "${1:-}" =~ ^(-h|--help)$ ]] && { usage; exit 0; }
./scripts/lint.sh
./scripts/test.sh all
ok "All checks passed"
