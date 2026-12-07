#!/usr/bin/env bash
# Static checks, the same as CI: Android lint (errors fail), Kotlin compiler warnings are shown,
# go vet and gofmt for the server, bash -n and shellcheck for the scripts, docker compose config,
# and the workflow YAML.
#
#   ./scripts/lint.sh
. "$(dirname "$0")/_lib.sh"
[[ "${1:-}" =~ ^(-h|--help)$ ]] && { usage; exit 0; }
fail=0

step "Android lint"
./gradlew --console=plain -q lintDebug >/dev/null || fail=1
errors="$(python3 -c "import json,sys;d=json.load(open('app/build/reports/lint-results-debug.sarif'));print(sum(1 for r in d['runs'] for x in r.get('results',[]) if x.get('level')=='error'))")"
warns="$(python3 -c "import json,sys;d=json.load(open('app/build/reports/lint-results-debug.sarif'));print(sum(1 for r in d['runs'] for x in r.get('results',[]) if x.get('level')!='error'))")"
if (( errors )); then warn "$errors lint error(s): app/build/reports/lint-results-debug.html"; fail=1; else ok "no errors ($warns warnings in app/build/reports/lint-results-debug.html)"; fi

step "Server"
out="$(go_run sh -c 'go mod download >/dev/null 2>&1; gofmt -l . ; go vet ./... 2>&1 | grep -v "^go: downloading"')" || true
if [[ -n "$out" ]]; then echo "$out"; warn "gofmt or go vet found problems (./scripts/format.sh fixes formatting)"; fail=1; else ok "gofmt and go vet clean"; fi
docker compose -f server/compose.yaml config --quiet && ok "compose.yaml valid" || fail=1

step "Scripts"
sh -n install.sh || { warn "syntax: install.sh"; fail=1; }
for f in scripts/*.sh; do bash -n "$f" || { warn "syntax: $f"; fail=1; }; done
if have shellcheck; then sc=(shellcheck); elif have docker; then sc=(docker run --rm -v "$ROOT:/mnt" -w /mnt koalaman/shellcheck:stable); else sc=(); fi
if (( ${#sc[@]} )); then
  "${sc[@]}" -S warning -x scripts/*.sh install.sh server/packaging/*.sh && ok "shellcheck clean" || fail=1
else warn "shellcheck not available (install it or Docker)"; fi

step "Workflows"
python3 - <<'PY' || fail=1
import sys, glob
try:
    import yaml
except ImportError:
    print("  (PyYAML not installed; skipped)"); sys.exit(0)
for f in glob.glob('.github/**/*.yml', recursive=True):
    yaml.safe_load(open(f))
print("  YAML parses")
PY

(( fail )) && die "Lint found problems." || ok "Lint passed"
