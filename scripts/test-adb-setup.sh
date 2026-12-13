#!/usr/bin/env bash
# Tests adb-setup.sh's device picking against a fake adb (no device needed):
# one TV next to an emulator, several devices (a number, "a" for all), the same TV on two ports,
# an emulator alone, --ip, --serial and FLUIDTV_ADB_SERIAL.
#
#   ./scripts/test-adb-setup.sh
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
fail=0

# The fake adb: `adb devices` prints $FAKE_DEVICES (one serial per line), getprop prints a model
# per serial, `adb connect X` answers "connected to X".
cat > "$tmp/adb" <<'FAKE'
#!/usr/bin/env bash
s=""; [[ "${1:-}" == -s ]] && { s="$2"; shift 2; }
case "$1" in
  devices) echo "List of devices attached"; while read -r d; do [[ -n "$d" ]] && printf '%s\tdevice\n' "$d"; done <<<"$FAKE_DEVICES" ;;
  connect) echo "connected to $2" ;;
  shell) [[ "$*" == *ro.product.model* ]] && case "$s" in emulator-*) echo "AOSP TV on x86" ;; *) echo "TV at $s" ;; esac ;;
  mdns) exit 1 ;;
esac
FAKE
chmod +x "$tmp/adb"

# expect "what" "wanted output" ENV=… -- args…
expect() {
  local what="$1" want="$2"; shift 2
  local envs=(); while [[ "$1" != -- ]]; do envs+=("$1"); shift; done; shift
  local got
  got="$(env FLUIDTV_ADB_BIN="$tmp/adb" FLUIDTV_NO_SCAN=1 "${envs[@]}" "$here/adb-setup.sh" --pick-only "$@" 2>/dev/null | tr '\n' ' ' | sed 's/ $//')"
  if [[ "$got" == "$want" ]]; then echo "✓ $what"; else echo "✗ $what: got \"$got\", wanted \"$want\""; fail=1; fi
}

expect "one TV next to an emulator: the TV" "192.168.1.41:5555" \
  FAKE_DEVICES=$'emulator-5554\n192.168.1.41:5555' --
expect "several devices: the number picked" "192.168.1.42:5555" \
  FAKE_DEVICES=$'192.168.1.41:5555\n192.168.1.42:5555\nemulator-5554' FLUIDTV_ADB_ANSWER=2 --
expect "several devices: a for all" "192.168.1.41:5555 192.168.1.42:5555 emulator-5554" \
  FAKE_DEVICES=$'192.168.1.41:5555\n192.168.1.42:5555\nemulator-5554' FLUIDTV_ADB_ANSWER=a --
expect "several devices: n connects a new one" "192.168.1.77:5555" \
  FAKE_DEVICES=$'192.168.1.41:5555\n192.168.1.42:5555' FLUIDTV_ADB_ANSWER=$'n\n192.168.1.77' --
expect "the same TV on two ports is one device" "192.168.1.41:5555" \
  FAKE_DEVICES=$'192.168.1.41:5555\n192.168.1.41:37123\nemulator-5554' --
expect "an emulator alone: the emulator" "emulator-5554" \
  FAKE_DEVICES=$'emulator-5554' --
expect "--ip connects to the TV's 5555" "192.168.1.50:5555" \
  FAKE_DEVICES=$'emulator-5554\n192.168.1.41:5555' -- --ip 192.168.1.50
expect "an address on its own works like --ip" "192.168.1.50:5555" \
  FAKE_DEVICES=$'emulator-5554' -- 192.168.1.50
expect "--serial picks a connected device" "emulator-5554" \
  FAKE_DEVICES=$'emulator-5554\n192.168.1.41:5555' -- --serial emulator-5554
expect "FLUIDTV_ADB_SERIAL picks one up front" "192.168.1.42:5555" \
  FAKE_DEVICES=$'192.168.1.41:5555\n192.168.1.42:5555' FLUIDTV_ADB_SERIAL=192.168.1.42:5555 --
expect "--all takes every device" "192.168.1.41:5555 emulator-5554" \
  FAKE_DEVICES=$'192.168.1.41:5555\nemulator-5554' -- --all
expect "--ip X --replace keeps both" "192.168.1.50:5555 +replace" \
  FAKE_DEVICES=$'emulator-5554' -- --ip 192.168.1.50 --replace
expect "--replace --ip X keeps both" "192.168.1.50:5555 +replace" \
  FAKE_DEVICES=$'emulator-5554' -- --replace --ip 192.168.1.50
expect "--undo with an address" "192.168.1.50:5555 +undo" \
  FAKE_DEVICES=$'emulator-5554' -- 192.168.1.50 --undo
expect "--update --ip X in either order" "192.168.1.50:5555 +update" \
  FAKE_DEVICES=$'emulator-5554' -- --update --ip 192.168.1.50
expect "--ip X --restart" "192.168.1.50:5555 +restart" \
  FAKE_DEVICES=$'emulator-5554' -- --ip 192.168.1.50 --restart
# Piped into bash, as the docs say: adb must not eat the rest of the script (it ends with "Done").
out="$(FLUIDTV_ADB_BIN="$tmp/adb" FLUIDTV_NO_SCAN=1 FAKE_DEVICES=$'192.168.1.41:5555' bash -s -- --pick-only --replace < "$here/adb-setup.sh" 2>/dev/null | tr '\n' ' ')"
[[ "$out" == "192.168.1.41:5555 +replace " ]] && echo "✓ piped into bash with options after -s --" || { echo "✗ piped: got \"$out\""; fail=1; }
exit "$fail"
