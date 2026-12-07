#!/usr/bin/env bash
# Remote-control UI checks on a TV or the emulator (FluidTV installed and past setup).
#
#   ./scripts/ui-test.sh            the connected device (./scripts/emulator.sh starts one)
#   ./scripts/ui-test.sh --package io.github.lin8x.fluidtv
#
# Settings, D-pad: in the category list and in every category, each press of Down moves exactly
# one row down, and Up retraces exactly the same rows. It reads what's focused from Android's
# accessibility tree after every press. Exits 1 on any skip.
. "$(dirname "$0")/_lib.sh"
pkg="$APP_ID.debug"
while [[ $# -gt 0 ]]; do
  case "$1" in -h|--help) usage; exit 0 ;; --package) pkg="${2:?}"; shift 2 ;; *) die "Unknown option $1" ;; esac
done
adb="$(adb_bin)"; [[ "$("$adb" get-state 2>/dev/null)" == device ]] || die "No device connected"
have python3 || die "Needs python3"
sh() { "$adb" shell "$@" | tr -d '\r'; }
key() { sh input keyevent "$1"; sleep 0.45; }

# The focused row's label: the first text under the focused node.
focused() {
  sh uiautomator dump /sdcard/fluidtv-ui.xml >/dev/null 2>&1
  sh cat /sdcard/fluidtv-ui.xml | python3 -c '
import sys, xml.etree.ElementTree as E
t = E.fromstring(sys.stdin.read())
for n in t.iter("node"):
    if n.get("focused") == "true":
        for c in n.iter("node"):
            if c.get("text"):
                print(c.get("text")); sys.exit()
print("")'
}

fail=0
# Walks one list: Down until focus stops moving, then Up back to the top, checking each step.
walk() {
  local where="$1" down=() up=() cur prev
  cur="$(focused)"; down+=("$cur")
  for _ in $(seq 1 40); do
    key 20; prev="$cur"; cur="$(focused)"
    [[ "$cur" == "$prev" ]] && break
    down+=("$cur")
  done
  up=("$cur")
  for _ in $(seq 2 "${#down[@]}"); do key 19; up+=("$(focused)"); done
  local n=${#down[@]} i
  for ((i = 0; i < n; i++)); do
    if [[ "${up[$i]}" != "${down[$((n - 1 - i))]}" ]]; then
      warn "$where: Up went to \"${up[$i]}\", expected \"${down[$((n - 1 - i))]}\" (a skipped or repeated row)"
      fail=1; return
    fi
  done
  # No row seen twice going down (Down skipping back would repeat one).
  if [[ "$(printf '%s\n' "${down[@]}" | sort | uniq -d | head -n1)" != "" ]]; then
    warn "$where: Down visited a row twice: $(printf '%s\n' "${down[@]}" | sort | uniq -d | head -n1)"; fail=1; return
  fi
  ok "$where: $n rows, Down and Up move one row at a time"
}

step "Settings, D-pad one row at a time"
sh am start -n "$pkg/$APP_ID.MainActivity" >/dev/null; sleep 3
key 4; key 4
sh am start -n "$pkg/$APP_ID.MainActivity" --es fluidtv.go settings >/dev/null 2>&1; sleep 2
walk "Settings › categories"
groups=("Appearance" "Home screen" "Profiles" "Notifications and phone" "Devices and linking" "Privacy and security" "System")
for g in "${!groups[@]}"; do
  key 4; key 4
  sh am start -n "$pkg/$APP_ID.MainActivity" --es fluidtv.go settings >/dev/null 2>&1; sleep 1.5
  for _ in $(seq 1 "$((g + 1))"); do key 20; done   # row 0 is Search settings
  key 23; sleep 0.8
  walk "Settings › ${groups[$g]}"
done
key 4; key 4; key 4
(( fail )) && die "D-pad skipped rows" || ok "UI checks passed"
