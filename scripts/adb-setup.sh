#!/usr/bin/env bash
# Sets FluidTV up on your TV from your computer, over Wi-Fi, in one go. No arguments needed:
#
#   ./scripts/adb-setup.sh                      finds the TV on your network by itself
#   ./scripts/adb-setup.sh 192.168.1.50         or tell it the TV's address
#   ./scripts/adb-setup.sh --replace            also make Home always open FluidTV (turns Google TV's
#                                               own home screen off; undo with --undo)
#   ./scripts/adb-setup.sh --undo               give Home back to Google TV
#   ./scripts/adb-setup.sh --install FILE.apk   install or update FluidTV from a file first
#
# Works on its own too (it doesn't need the rest of this repository):
#   curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash
#
# What it does: connects, waits while you press "Allow" on the TV, then lifts Android's
# "Restricted setting" block and turns on what FluidTV needs (Accessibility for the Home button,
# usage access for the Continue row, notification access, all files access for Files), and checks
# each one worked. Steps for people: docs/adb.md.
set -o pipefail

APP_ID="io.github.lin8x.fluidtv"
LAUNCHER="com.google.android.apps.tv.launcherx"
REPO="Lin8x/FluidTV-Launcher"

if [[ -t 1 ]]; then B=$'\e[1m'; G=$'\e[32m'; Y=$'\e[33m'; R=$'\e[31m'; N=$'\e[0m'; else B=""; G=""; Y=""; R=""; N=""; fi
say()  { printf '%s\n' "$*"; }
ok()   { printf '%s✓%s %s\n' "$G" "$N" "$*"; }
note() { printf '%s•%s %s\n' "$Y" "$N" "$*"; }
# stop: one plain line about what to do next, then exit.
stop() { printf '\n%s✗ %s%s\n' "$R" "$*" "$N" >&2; exit 1; }
ask()  { local a; read -r -p "$1" a </dev/tty || true; printf '%s' "$a"; }

addr=""; replace=0; undo=0; apk=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    -h|--help) sed -n '2,13p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    --replace) replace=1; shift ;;
    --undo) undo=1; shift ;;
    --install) apk="${2:?--install needs an APK file}"; shift 2 ;;
    -) addr="-"; shift ;;
    -*) stop "Unknown option $1. Run it with --help to see the options." ;;
    *) addr="$1"; shift ;;
  esac
done

# ---------------------------------------------------------------- adb itself
os="$(uname -s 2>/dev/null || echo unknown)"
find_adb() {
  command -v adb 2>/dev/null && return
  for p in "${ANDROID_HOME:-}/platform-tools/adb" "$HOME/Android/Sdk/platform-tools/adb" "$HOME/Library/Android/sdk/platform-tools/adb" \
           "/opt/homebrew/bin/adb" "/usr/local/bin/adb"; do
    [[ -x "$p" ]] && { echo "$p"; return; }
  done
}
install_hint() {
  case "$os" in
    Darwin) echo "brew install android-platform-tools" ;;
    Linux)
      if command -v apt-get >/dev/null; then echo "sudo apt install adb"
      elif command -v dnf >/dev/null; then echo "sudo dnf install android-tools"
      elif command -v pacman >/dev/null; then echo "sudo pacman -S android-tools"
      elif command -v zypper >/dev/null; then echo "sudo zypper install android-tools"
      else echo "install your distribution's android-tools (or adb) package"; fi ;;
    MINGW*|MSYS*|CYGWIN*) echo "winget install Google.PlatformTools" ;;
    *) echo "install Android platform-tools from https://developer.android.com/tools/releases/platform-tools" ;;
  esac
}
ADB="$(find_adb)"
[[ -n "$ADB" ]] || stop "adb isn't installed. Install it with this command, then run this again:
    $(install_hint)"

# ---------------------------------------------------------------- finding the TV
# Your computer's own address, and from it the network to look on (like 192.168.1).
my_ip() {
  local ip=""
  if command -v ip >/dev/null; then ip="$(ip -4 route get 1.1.1.1 2>/dev/null | sed -n 's/.* src \([0-9.]*\).*/\1/p' | head -n1)"; fi
  [[ -z "$ip" && "$os" == Darwin ]] && ip="$(ipconfig getifaddr en0 2>/dev/null || ipconfig getifaddr en1 2>/dev/null)"
  [[ -z "$ip" ]] && ip="$(hostname -I 2>/dev/null | awk '{print $1}')"
  echo "$ip"
}
# Anything on the network answering on port 5555 (Network debugging), plus what adb's own mDNS sees.
scan() {
  local net="$1" found=() i
  # TVs with Wireless debugging (Android 11+) that this computer has paired with before.
  if "$ADB" mdns check >/dev/null 2>&1; then
    while read -r _ kind hp; do [[ "$kind" == _adb-tls-connect* && -n "$hp" ]] && found+=("$hp"); done < <("$ADB" mdns services 2>/dev/null || true)
  fi
  # Ask every address at once; whoever hasn't answered within a second isn't a TV with debugging on.
  local tmp pids=(); tmp="$(mktemp -d)"
  for i in $(seq 1 254); do
    ( (exec 3<>"/dev/tcp/$net.$i/5555") 2>/dev/null && echo "$net.$i" > "$tmp/$i" ) &
    pids+=($!)
  done
  sleep 1.2
  kill "${pids[@]}" 2>/dev/null
  wait 2>/dev/null
  for i in $(seq 1 254); do [[ -f "$tmp/$i" ]] && found+=("$(cat "$tmp/$i")"); done
  rm -rf "$tmp"
  printf '%s\n' "${found[@]}" | awk 'NF && !seen[$0]++'
}
where_ip="On the TV: Settings › Network & Internet › your Wi-Fi network. The TV's IP address is listed there."
if [[ -z "$addr" ]]; then
  me="$(my_ip)"
  if [[ "$me" =~ ^([0-9]+\.[0-9]+\.[0-9]+)\.[0-9]+$ ]]; then
    say "${B}Looking for your TV on the network (${BASH_REMATCH[1]}.x)…${N}"
    tvs=(); while IFS= read -r t; do [[ -n "$t" ]] && tvs+=("$t"); done < <(scan "${BASH_REMATCH[1]}")
  else
    tvs=()
  fi
  if (( ${#tvs[@]} == 1 )); then
    addr="${tvs[0]}"; ok "Found a TV at $addr"
  elif (( ${#tvs[@]} > 1 )); then
    say "Found more than one device that allows debugging:"
    for i in "${!tvs[@]}"; do say "  $((i + 1)). ${tvs[$i]}"; done
    pick="$(ask "Which one is your TV? Type its number and press Enter: ")"
    if ! [[ "$pick" =~ ^[0-9]+$ ]] || (( pick < 1 || pick > ${#tvs[@]} )); then stop "That isn't one of the numbers. Run this again."; fi
    addr="${tvs[$((pick - 1))]}"
  else
    note "Didn't find the TV by itself: Network debugging is probably still off on the TV (docs/adb.md, steps 1 and 2)."
    say "  • If the TV's Developer options has ${B}Wireless debugging${N} instead of Network debugging, type ${B}w${N} and press Enter."
    say "  • Otherwise type the TV's IP address. $where_ip"
    addr="$(ask "IP address (for example 192.168.1.50), or w: ")"
    [[ -n "$addr" ]] || stop "No address typed. Run this again when you have the TV's IP address."
  fi
fi

# Wireless debugging (Android 11+): pair once with the 6-digit code the TV shows, then connect.
if [[ "$addr" == [wW] ]]; then
  say ""
  say "${B}On the TV:${N} Settings › System › Developer options › Wireless debugging: turn it on, then pick ${B}Pair device with pairing code${N}."
  say "The TV shows an IP address and port (like 192.168.1.50:37123) and a 6-digit code."
  hp="$(ask "Type the IP address and port from that box: ")"
  code="$(ask "Type the 6-digit code: ")"
  out="$("$ADB" pair "$hp" "$code" 2>&1 || true)"
  [[ "$out" == *"Successfully paired"* ]] || stop "Pairing didn't work ($out). Open Pair device with pairing code again on the TV and type the new numbers."
  ok "Paired"
  say "Now go back one screen on the TV: under Wireless debugging it shows ${B}IP address & Port${N} (a different port)."
  addr="$(ask "Type that IP address and port: ")"
  [[ "$addr" == *:* ]] || stop "That needs the port too, like 192.168.1.50:41234. Run this again."
fi

# ---------------------------------------------------------------- connecting
if [[ "$addr" != "-" ]]; then
  [[ "$addr" == *:* ]] || addr="$addr:5555"
  say "${B}Connecting to the TV at ${addr%:5555}…${N}"
  out="$("$ADB" connect "$addr" 2>&1 || true)"
  case "$out" in
    *"connected to"*) ;;
    *refused*) stop "The TV refused the connection: Network debugging is off. On the TV: Settings › System › Developer options › Network debugging (turn it on), then run this again." ;;
    *"No route"*|*"timed out"*|*unreachable*) stop "Can't reach ${addr%:5555}. Check the address ($where_ip) and that the computer is on the same Wi-Fi." ;;
    *) stop "Couldn't connect ($out). Check Network debugging is on, then run this again." ;;
  esac
  export ANDROID_SERIAL="$addr"
fi

state() { "$ADB" get-state 2>/dev/null || true; }
if [[ "$(state)" != device ]]; then
  say ""
  say "${B}Now look at the TV.${N} A box appears: \"Allow debugging?\" (or \"Allow network debugging?\")."
  say "Pick ${B}Always allow from this computer${N}, then ${B}OK${N} (or Allow)."
  for s in $(seq 60 -1 1); do
    [[ "$(state)" == device ]] && break
    printf '\r  Waiting for you to press OK on the TV… %2ds ' "$s"; sleep 1
  done
  printf '\r%60s\r' ""
  if [[ "$(state)" != device ]]; then
    "$ADB" disconnect "$addr" >/dev/null 2>&1 || true
    stop "The TV didn't allow it in time. Run this again and press OK on the TV when the box shows. (No box? Turn Network debugging off and on again on the TV.)"
  fi
fi
sh() { "$ADB" shell "$@" 2>/dev/null | tr -d '\r'; }
# has PATTERN CMD…: the TV's answer to CMD contains PATTERN (asks a few times: some settings take a moment).
has() { local p="$1" i; shift; for i in 1 2 3 4 5; do [[ "$(sh "$@")" == *"$p"* ]] && return 0; sleep 0.6; done; return 1; }
ok "Connected to $(sh getprop ro.product.model) (Android $(sh getprop ro.build.version.release))"

# ---------------------------------------------------------------- FluidTV on the TV
if [[ -n "$apk" ]]; then
  [[ -f "$apk" ]] || stop "There's no file called $apk. Check the name and run this again."
  say "Installing $(basename "$apk")…"
  "$ADB" install -r "$apk" >/dev/null || stop "Couldn't install $(basename "$apk"). Check it's a FluidTV APK, then run this again."
  ok "Installed"
fi
pkg=""; for p in "$APP_ID" "$APP_ID.debug"; do [[ -n "$(sh pm path "$p")" ]] && { pkg="$p"; break; }; done
if [[ -z "$pkg" ]]; then
  abi="$(sh getprop ro.product.cpu.abi)"
  case "$abi" in arm64-v8a) f="FluidTV-arm64-v8a.apk" ;; armeabi*) f="FluidTV-armeabi-v7a.apk" ;; x86_64) f="FluidTV-x86_64.apk" ;; *) f="FluidTV-universal.apk" ;; esac
  yn="$(ask "FluidTV isn't on this TV yet. Download the newest ($f) from GitHub and install it? [Y/n] ")"
  [[ "$yn" =~ ^[Nn] ]] && stop "Install FluidTV on the TV first (docs/installation.md), then run this again."
  tmp="$(mktemp -d)"
  base="https://github.com/$REPO/releases/latest/download"
  if ! curl -fsSL -o "$tmp/$f" "$base/$f" || ! curl -fsSL -o "$tmp/SHA256SUMS" "$base/SHA256SUMS"; then
    stop "Couldn't download FluidTV. Check the computer is online, then run this again."
  fi
  want="$(awk -v f="$f" '$2 == f || $2 == "*"f {print $1}' "$tmp/SHA256SUMS")"
  got="$( (sha256sum "$tmp/$f" 2>/dev/null || shasum -a 256 "$tmp/$f") | awk '{print $1}')"
  [[ -n "$want" && "$want" == "$got" ]] || stop "The download doesn't match its checksum, so it wasn't installed. Run this again later."
  say "Installing $f…"
  "$ADB" install -r "$tmp/$f" >/dev/null || stop "Couldn't install FluidTV on the TV. Make sure there's free space, then run this again."
  rm -rf "$tmp"; pkg="$APP_ID"; ok "FluidTV installed"
fi

if (( undo )); then
  say "${B}Giving Home back to Google TV…${N}"
  sh pm enable "$LAUNCHER" >/dev/null
  sh cmd package set-home-activity "$LAUNCHER/.home.HomeActivity" >/dev/null
  sh settings put secure enabled_accessibility_services null
  sh am start -a android.intent.action.MAIN -c android.intent.category.HOME -p "$LAUNCHER" >/dev/null
  say ""; say "${G}${B}Done. Press Home on your remote.${N} (Google TV's home is back; FluidTV is still in your apps.)"
  exit 0
fi

# ---------------------------------------------------------------- the settings, each checked
say "${B}Setting FluidTV up…${N}"
problems=()
sdk="$(sh getprop ro.build.version.sdk)"
if (( ${sdk:-0} >= 33 )); then
  sh appops set "$pkg" ACCESS_RESTRICTED_SETTINGS allow
  has allow appops get "$pkg" ACCESS_RESTRICTED_SETTINGS && ok "Android's \"Restricted setting\" block lifted" || problems+=("restricted settings")
fi
svc="$pkg/io.github.lin8x.fluidtv.service.HomeService"
cur="$(sh settings get secure enabled_accessibility_services)"
if [[ "$cur" == null || -z "$cur" ]]; then new="$svc"; elif [[ "$cur" == *"$svc"* ]]; then new="$cur"; else new="$cur:$svc"; fi
sh settings put secure enabled_accessibility_services "$new"
sh settings put secure accessibility_enabled 1
has "$svc" settings get secure enabled_accessibility_services && ok "Home button and phone remote work (Accessibility on)" || problems+=("Accessibility")
sh appops set "$pkg" GET_USAGE_STATS allow
has allow appops get "$pkg" GET_USAGE_STATS && ok "Continue row (usage access)" || problems+=("usage access")
sh cmd notification allow_listener "$pkg/io.github.lin8x.fluidtv.service.NotifListener"
has "$pkg/" settings get secure enabled_notification_listeners && ok "Notifications" || problems+=("notification access")
sh appops set "$pkg" MANAGE_EXTERNAL_STORAGE allow
has allow appops get "$pkg" MANAGE_EXTERNAL_STORAGE && ok "Files app (all files access)" || problems+=("all files access")

if (( replace )); then
  sh cmd package set-home-activity "$pkg/io.github.lin8x.fluidtv.MainActivity" >/dev/null
  if [[ -n "$(sh pm list packages "$LAUNCHER")" ]]; then
    sh pm disable-user --user 0 "$LAUNCHER" >/dev/null
    has "$LAUNCHER" pm list packages -d "$LAUNCHER" && ok "Home always opens FluidTV (undo: run this with --undo)" || problems+=("making FluidTV the only home")
  fi
fi

sh am start -n "$pkg/io.github.lin8x.fluidtv.MainActivity" >/dev/null
say ""
if (( ${#problems[@]} )); then
  list="$(IFS=,; echo "${problems[*]}")"
  stop "Almost: ${list//,/, } didn't stick. Restart the TV (hold Power, Restart), then run this again."
fi
say "${G}${B}Done. Press Home on your remote.${N}"
