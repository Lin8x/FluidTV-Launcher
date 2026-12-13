#!/usr/bin/env bash
# Remote-control UI checks on a TV or the emulator (FluidTV installed and past setup).
#
#   ./scripts/ui-test.sh            the connected device (./scripts/emulator.sh starts one)
#   ./scripts/ui-test.sh --package io.github.lin8x.fluidtv
#
# 1. Settings, D-pad: in the category list and in every category, each press of Down moves exactly
#    one row down, and Up retraces exactly the same rows.
# 2. Home rows line up: every row's first tile starts on the row-title edge (the shared inset),
#    after moving to the end of a row and back, and after moving up and down between rows; the
#    focused tile never goes past the right inset.
# It reads what's focused and where tiles are from Android's accessibility tree. Exits 1 on any miss.
. "$(dirname "$0")/_lib.sh"
pkg="$APP_ID.debug"
while [[ $# -gt 0 ]]; do
  case "$1" in -h|--help) usage; exit 0 ;; --package) pkg="${2:?}"; shift 2 ;; *) die "Unknown option $1" ;; esac
done
adb="$(adb_bin)"; serial="$(adb_device)" || exit 1
[[ "$("$adb" -s "$serial" get-state 2>/dev/null)" == device ]] || die "$serial isn't answering"
have python3 || die "Needs python3"
sh() { "$adb" -s "$serial" shell "$@" | tr -d '\r'; }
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

# Picks the first profile when "Who's watching?" shows at start.
picker() {
  sh uiautomator dump /sdcard/fluidtv-ui.xml >/dev/null 2>&1
  if sh cat /sdcard/fluidtv-ui.xml | grep -q "Who's watching"; then key 23; sleep 2; fi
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
picker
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

# ---------------------------------------------------------------- Home rows line up
step "Home rows: one left edge, nothing cut off"
# Prints "title_left|first_tile_left per row|focused_right|screen_width" from the tree.
rows() {
  sh uiautomator dump /sdcard/fluidtv-ui.xml >/dev/null 2>&1
  sh cat /sdcard/fluidtv-ui.xml | python3 -c '
import sys, re, xml.etree.ElementTree as E
t = E.fromstring(sys.stdin.read())
b = lambda n: [int(x) for x in re.findall(r"\d+", n.get("bounds"))]
W = b(t.find(".//node"))[2]
firsts, fr = [], -1
for row in t.iter("node"):
    if row.get("resource-id", "").endswith("homerow"):
        tiles = [n for n in row.iter("node") if n.get("resource-id", "").endswith("tile")]
        if tiles: firsts.append(min(b(n)[0] for n in tiles))
# The focused tile: the tile inside the focused node (or the focused node itself).
for n in t.iter("node"):
    if n.get("focused") == "true":
        for c in n.iter("node"):
            if c.get("resource-id", "").endswith("tile"): fr = b(c)[2]
titles = [b(n)[0] for n in t.iter("node") if n.get("text") in ("Apps", "Favourites", "Continue", "Widgets", "Games", "Video", "Music")]
print("%s|%s|%s|%s" % (titles[0] if titles else -1, ",".join(map(str, firsts)), fr, W))'
}
home_check() {
  local what="$1" r inset firsts fr W
  r="$(rows)"; IFS="|" read -r inset firsts fr W <<<"$r"
  [[ "$inset" == -1 || -z "$firsts" ]] && { warn "$what: couldn't read the rows ($r)"; fail=1; return; }
  # Rows you aren't in rest at the inset; a focused tile may grow by its focus scale (1.06) and ring.
  local tol=$(( W / 60 )) f
  IFS=, read -ra fs <<<"$firsts"
  for f in "${fs[@]}"; do
    if (( f > inset + tol || f < inset - tol )) && (( f > 0 )); then warn "$what: a row starts at x=$f, the inset is x=$inset"; fail=1; return; fi
  done
  if (( fr > W - inset + tol )); then warn "$what: the focused tile ends at x=$fr, past the right inset ($(( W - inset )))"; fail=1; return; fi
  ok "$what: rows start at x=$inset, focused tile inside the insets"
}
sh am force-stop "$pkg"; sh am start -n "$pkg/$APP_ID.MainActivity" >/dev/null; sleep 5
picker
key 20; key 20; sleep 1
home_check "At rest"
for _ in $(seq 1 12); do key 22; done; sleep 1
home_check "End of a row"
key 19; sleep 1; home_check "Up a row"
key 20; sleep 1; home_check "Back down"
for _ in $(seq 1 14); do key 21; done; sleep 1
home_check "Back to the first tile"
# ---------------------------------------------------------------- layers keep the keys
step "Settings open: keys stay in Settings, nothing opens behind it"
top() { sh dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" | head -n1; }
wins() { sh dumpsys activity activities | grep -E "ActivityRecord\{[^}]*$pkg/[^ ]*MainActivity" | grep -oE " t[0-9]+" | sort -u | wc -l; }
sh am start -n "$pkg/$APP_ID.MainActivity" --es fluidtv.go settings >/dev/null 2>&1; sleep 2
key 20; key 20; key 23; sleep 2
if [[ "$(top)" != *"$pkg/"* ]]; then warn "An app opened behind Settings: $(top)"; fail=1
elif ! sh uiautomator dump /sdcard/fluidtv-ui.xml >/dev/null 2>&1 || ! sh cat /sdcard/fluidtv-ui.xml | grep -q 'text="‹ Settings"\|text="Settings"'; then warn "Settings closed: the keys went to the home screen"; fail=1
else ok "Down, Down, OK moved inside Settings; FluidTV still in front"; fi
key 4; key 4; key 4
(( $(wins) <= 1 )) && ok "One FluidTV window" || { warn "$(wins) FluidTV windows: focus can land in the wrong one"; fail=1; }
(( fail )) && die "UI checks failed" || ok "UI checks passed"
