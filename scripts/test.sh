#!/usr/bin/env bash
# Runs the tests.
#
#   ./scripts/test.sh [all]      unit + server + scripts + smoke (default)
#   ./scripts/test.sh unit       Android JVM tests (app/src/test): crypto known-answer vectors,
#                                tampering and wrong passphrases, old backups, sync conflicts,
#                                update and backup rules
#   ./scripts/test.sh server     Go tests for the server API (httptest)
#   ./scripts/test.sh scripts    the scripts themselves (version, asset list, status --json)
#   ./scripts/test.sh smoke      builds every artifact and checks it: each APK's package, version
#                                and signature; the server image answers /api/ping with its version
. "$(dirname "$0")/_lib.sh"
what="${1:-all}"
[[ "$what" =~ ^(-h|--help)$ ]] && { usage; exit 0; }
v="$(version)"

unit() {
  step "Unit tests"
  run ./gradlew --console=plain -q testDebugUnitTest
  python3 - <<'PY'
import glob, xml.etree.ElementTree as E
t = f = 0
for p in glob.glob('app/build/test-results/testDebugUnitTest/*.xml'):
    r = E.parse(p).getroot(); t += int(r.get('tests')); f += int(r.get('failures')) + int(r.get('errors'))
print(f"  {t} tests, {f} failed")
PY
  ok "unit tests passed"
}

server() {
  step "Server tests"
  go_run go test -count=1 ./...
  ok "server tests passed"
}

scripts_() {
  step "Script tests"
  ./scripts/version.sh >/dev/null
  if ./scripts/version.sh 1.2 >/dev/null 2>&1; then die "version.sh accepted a bad version"; fi
  [[ "$(./scripts/release-assets.sh | wc -l)" -ge 9 ]] || die "release-assets.sh lists too few files"
  ./scripts/test-adb-setup.sh >/dev/null || die "adb-setup.sh picks the wrong device (./scripts/test-adb-setup.sh)"
  ./scripts/status.sh --no-fetch --json --offline | python3 -c "import json,sys; d=json.load(sys.stdin); assert d['local']['version']" || die "status.sh --json is not valid JSON"
  ok "script tests passed"
}

smoke() {
  step "Smoke test: Android"
  run ./gradlew --console=plain -q assembleDebug
  aapt2="$(build_tool aapt2)"; apksigner="$(build_tool apksigner)"
  [[ -x "$aapt2" && -x "$apksigner" ]] || die "build-tools missing (aapt2, apksigner); run ./scripts/setup.sh"
  n=0
  for f in app/build/outputs/apk/debug/*.apk; do
    full="$("$aapt2" dump badging "$f" 2>/dev/null || true)"; badge="${full%%$'\n'*}"
    grep -q "name='$APP_ID.debug'" <<<"$badge" || die "$f: wrong package ($badge)"
    grep -q "versionName='$v-debug'" <<<"$badge" || die "$f: wrong version ($badge)"
    "$apksigner" verify "$f" >/dev/null || die "$f: signature does not verify"
    grep -q "leanback-launchable-activity" <<<"$full" || die "$f: not launchable on Android TV"
    n=$((n + 1))
  done
  (( n >= 4 )) || die "expected 4 APKs (3 ABIs and universal), found $n"
  ok "$n APKs: package, version $v, signature, TV launcher entry"

  step "Smoke test: server image"
  run docker build -q --build-arg "VERSION=$v" -t "fluidtv-server:smoke" server >/dev/null
  cid="$(docker run -d --rm -e FLUIDTV_MDNS=0 -e FLUIDTV_CODE=000000 -p 127.0.0.1::8686 fluidtv-server:smoke)"
  trap 'docker rm -f "$cid" >/dev/null 2>&1 || true' RETURN
  port="$(docker port "$cid" 8686/tcp | head -1 | sed 's/.*://')"
  for _ in $(seq 1 20); do curl -fs "http://127.0.0.1:$port/api/ping" >/dev/null && break; sleep 0.5; done
  ping="$(curl -fs "http://127.0.0.1:$port/api/ping")" || die "server did not answer"
  grep -q "\"version\":\"$v\"" <<<"$ping" || die "server reports the wrong version: $ping"
  ok "server image answers /api/ping as $v"
}

case "$what" in
  unit) unit ;; server) server ;; scripts) scripts_ ;; smoke) smoke ;;
  all) unit; server; scripts_; smoke ;;
  *) die "Unknown suite: $what" ;;
esac
