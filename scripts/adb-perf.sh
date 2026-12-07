#!/usr/bin/env bash
# Measures how smooth FluidTV is on a TV (or the emulator) and prints a short report to share.
#
#   ./scripts/adb-perf.sh 192.168.1.50      your TV, over network debugging
#   ./scripts/adb-perf.sh -                 the TV or emulator that's already connected
#   ./scripts/adb-perf.sh - --package io.github.lin8x.fluidtv.debug
#
# It opens FluidTV's home screen, presses the D-pad along a row (5 right, 5 left, three times,
# like holding the remote), then single presses with a pause, and reads Android's own frame
# statistics (dumpsys gfxinfo). Nothing on the TV is changed. Turn on Network debugging first
# (see ./scripts/adb-setup.sh --help) and don't touch the remote while it runs (about 40 s).
. "$(dirname "$0")/_lib.sh"

addr=""; pkg=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    -h|--help) usage; exit 0 ;;
    --package) pkg="${2:?}"; shift 2 ;;
    -) addr="-"; shift ;;
    -*) die "Unknown option $1 (see --help)" ;;
    *) addr="$1"; shift ;;
  esac
done
[[ -n "$addr" ]] || die "Give the TV's address, or - for the connected one (see --help)"
adb="$(adb_bin)"; [[ -x "$adb" ]] || die "adb not found; run ./scripts/setup.sh"
if [[ "$addr" != "-" ]]; then
  [[ "$addr" == *:* ]] || addr="$addr:5555"
  "$adb" connect "$addr" >/dev/null 2>&1 || true
  export ANDROID_SERIAL="$addr"
fi
[[ "$("$adb" get-state 2>/dev/null)" == device ]] || die "No TV connected. Is Network debugging on?"
sh() { "$adb" shell "$@" | tr -d '\r'; }
if [[ -z "$pkg" ]]; then for p in "$APP_ID" "$APP_ID.debug"; do sh pm path "$p" >/dev/null 2>&1 && { pkg="$p"; break; }; done; fi
[[ -n "$pkg" ]] || die "FluidTV isn't installed on this device"
key() { sh input keyevent "$1"; sleep "${2:-0.25}"; }

step "Opening FluidTV"
sh am start -n "$pkg/$APP_ID.MainActivity" >/dev/null; sleep 4
# Close anything open, then go to the second row of the home screen.
key 4 0.5; key 4 0.5; key 20 0.5; key 20 1

step "Holding the D-pad along a row"
sh dumpsys gfxinfo "$pkg" reset >/dev/null
for _ in 1 2 3; do for _ in 1 2 3 4 5; do key 22; done; for _ in 1 2 3 4 5; do key 21; done; done
sleep 1
held="$(sh dumpsys gfxinfo "$pkg")"
fs="$(sh dumpsys gfxinfo "$pkg" framestats)"

step "Single presses"
sh dumpsys gfxinfo "$pkg" reset >/dev/null
for k in 22 22 22 21 21 21; do key "$k" 1.6; done
single="$(sh dumpsys gfxinfo "$pkg")"

pick() { grep -m1 "$1" <<<"$2" | sed 's/^ *//'; }
frames1="$(pick "Total frames rendered" "$single" | grep -o '[0-9]*$')"
split="$(awk -F, '
  /^Flags,/ { for (i = 1; i <= NF; i++) h[$i] = i; next }
  h["Flags"] && $1 == "0" && NF > 10 {
    ui[++n] = ($(h["SyncQueued"]) - $(h["HandleInputStart"])) / 1e6
    rt[n] = ($(h["FrameCompleted"]) - $(h["SyncStart"])) / 1e6
  }
  function med(a, n,   i, j, t) { for (i = 1; i <= n; i++) for (j = i + 1; j <= n; j++) if (a[j] < a[i]) { t = a[i]; a[i] = a[j]; a[j] = t } return a[int((n + 1) / 2)] }
  END { if (n) printf "UI thread median %.1f ms, render thread median %.1f ms (%d frames)", med(ui, n), med(rt, n), n }' <<<"$fs")"

echo
echo "${B}FluidTV smoothness report${N} (copy everything below and send it)"
echo "----"
echo "Device: $(sh getprop ro.product.manufacturer) $(sh getprop ro.product.model), Android $(sh getprop ro.build.version.release)"
echo "Memory: $(sh cat /proc/meminfo | awk '/MemTotal/ {printf "%.1f GB", $2 / 1048576}')"
echo "GPU: $(sh dumpsys SurfaceFlinger | grep -m1 'GLES:' | sed 's/^ *GLES: //' | cut -c1-90)"
echo "FluidTV: $pkg $(sh dumpsys package "$pkg" | grep -m1 versionName | sed 's/.*=//')"
echo "Held D-pad: $(pick 'Total frames rendered' "$held" | grep -o '[0-9]*$') frames, $(pick 'Janky frames:' "$held" | sed 's/Janky frames: //') janky"
echo "  $(pick '50th percentile' "$held") · $(pick '90th percentile' "$held") · $(pick '99th percentile' "$held")"
echo "  ${split:-frame split not available}"
echo "Single press: about $(( ${frames1:-0} / 6 )) frames ($(( ${frames1:-0} * 1000 / 6 / 60 )) ms) of animation per press, $(pick 'Janky frames:' "$single" | sed 's/Janky frames: //') janky"
echo "----"
