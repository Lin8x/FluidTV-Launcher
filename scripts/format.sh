#!/usr/bin/env bash
# Formats what has a formatter: gofmt for the server, shfmt for the scripts (if installed).
# Kotlin follows the style already in the code (dense, one-screen functions); no formatter is
# enforced on it so diffs stay small.
#
#   ./scripts/format.sh
. "$(dirname "$0")/_lib.sh"
[[ "${1:-}" =~ ^(-h|--help)$ ]] && { usage; exit 0; }
step "gofmt"; go_run gofmt -w . && ok "server formatted"
if have shfmt; then step "shfmt"; shfmt -w -i 2 -ci scripts/*.sh && ok "scripts formatted"; else warn "shfmt not installed; scripts left as they are"; fi
