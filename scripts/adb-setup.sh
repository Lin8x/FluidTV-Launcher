#!/usr/bin/env bash
# Sets FluidTV up on your TV from your computer in one go: picks the device, installs FluidTV if it
# isn't there, and grants every permission and setting it can use, checking each one.
#
#   ./scripts/adb-setup.sh                   lists connected devices to pick from (or finds the TV)
#   ./scripts/adb-setup.sh 192.168.1.50      a TV by its address (same as --ip)
#   ./scripts/adb-setup.sh --ip 192.168.1.50 connect to this TV and set it up
#   ./scripts/adb-setup.sh --serial SERIAL   an already-connected device (as `adb devices` names it)
#   ./scripts/adb-setup.sh --all             every connected device, one after the other
#   ./scripts/adb-setup.sh --replace         also make Home always open FluidTV (turns Google TV's
#                                            own home screen off; undo with --undo)
#   ./scripts/adb-setup.sh --undo            give Home back to Google TV
#   ./scripts/adb-setup.sh --restart         FluidTV frozen? restart it, keeping the Home button working
#   ./scripts/adb-setup.sh --update          update FluidTV to the newest release (checked against its signature)
#   ./scripts/adb-setup.sh --apk F.apk       install a local build (same as --install)
#   ./scripts/adb-setup.sh --yes             don't ask (install the newest release if FluidTV is missing)
#
# With several devices connected (an emulator next to the TV) it lists them, numbered with their
# model and address: type a number, "a" for all, or "n" to connect another by IP. Every adb call
# names its device (-s), so "more than one device/emulator" can't happen. FLUIDTV_ADB_SERIAL works
# like --serial.
#
# Works on its own too (it doesn't need the rest of this repository):
#   curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash
#
# What it grants comes from the installed app's own permission list (its manifest), so it stays in
# step with FluidTV: Android's "Restricted setting" block, Accessibility (the Home button),
# notification access, usage access, display over other apps, install unknown apps, all files
# access, every runtime permission (media, nearby devices, notifications…), no battery
# optimisation, and FluidTV as the home app where Android allows it. Steps for people: docs/adb.md.
set -o pipefail

# Shown on the first line, so an old cached copy is easy to spot. Bump it when the script changes.
SCRIPT_VERSION="2026-12-13.3"
APP_ID="io.github.lin8x.fluidtv"
LAUNCHER="com.google.android.apps.tv.launcherx"
# Google TV's stand-in that takes Home over when its launcher is off (and turns the launcher back on).
WRAITH="com.google.android.tungsten.setupwraith"
REPO="Lin8x/FluidTV-Launcher"

if [[ -t 1 ]]; then B=$'\e[1m'; G=$'\e[32m'; Y=$'\e[33m'; R=$'\e[31m'; N=$'\e[0m'; else B=""; G=""; Y=""; R=""; N=""; fi
say()  { printf '%s\n' "$*"; }
ok()   { printf '%s✓%s %s\n' "$G" "$N" "$*"; }
bad()  { printf '%s✗%s %s\n' "$R" "$N" "$*"; }
skip() { printf '%s–%s %s\n' "$Y" "$N" "$*"; }
note() { printf '%s•%s %s\n' "$Y" "$N" "$*"; }
# stop: one plain line about what to do next, then exit.
stop() { printf '\n%s✗ %s%s\n' "$R" "$*" "$N" >&2; exit 1; }
# Answers come from the keyboard even when the script is piped into bash. FLUIDTV_ADB_ANSWER (tests)
# gives the answers instead, one per line (kept in a file: ask runs in subshells).
ans_file=""
if [[ -n "${FLUIDTV_ADB_ANSWER:-}" ]]; then ans_file="$(mktemp)"; printf '%s\n' "$FLUIDTV_ADB_ANSWER" > "$ans_file"; trap 'rm -f "$ans_file"' EXIT; fi
ask() {
  local a
  if [[ -n "$ans_file" ]]; then a="$(head -n1 "$ans_file")"; sed -i.bak 1d "$ans_file" && rm -f "$ans_file.bak"; printf '%s%s\n' "$1" "$a" >&2
  elif (( yes )); then a=""
  else read -r -p "$1" a </dev/tty || true; fi
  printf '%s' "$a"
}

# How to run this script again, for the commands it prints: the local file when run from a
# checkout, otherwise the curl line (piped into bash, $0 is just "bash").
URL="https://raw.githubusercontent.com/$REPO/main/scripts/adb-setup.sh"
if [[ -f "$0" && "$(basename "$0")" == adb-setup.sh ]]; then SELF="$0"; else SELF=""; fi
cmd() {
  local args="$*"; args="${args# }"
  if [[ -n "$SELF" ]]; then echo "$SELF${args:+ $args}"
  else echo "curl -fsSL $URL | bash${args:+ -s -- $args}"; fi
}
# for_dev SERIAL: the option that names this device again (--ip for a network TV, --serial otherwise).
for_dev() { if [[ "$1" =~ ^([0-9.]+):5555$ ]]; then echo "--ip ${BASH_REMATCH[1]}"; else echo "--serial $1"; fi; }
usage() {
  cat <<USAGE
Sets FluidTV up on your TV from this computer: picks the device, installs FluidTV if needed, and
grants every permission it can use, checking each one. Copy any of these:

  $(cmd "")
      lists connected devices to pick from (or finds the TV on your network)
  $(cmd --ip 192.168.1.50)
      this TV, by its address
  $(cmd --serial emulator-5554)
      a device that's already connected, by its name in "adb devices"
  $(cmd --all)
      every connected device
  $(cmd --ip 192.168.1.50 --replace)
      also make Home always open FluidTV (turns Google TV's own home screen off)
  $(cmd --ip 192.168.1.50 --undo)
      give Home back to Google TV
  $(cmd --ip 192.168.1.50 --restart)
      FluidTV frozen? Restart it (keeps the Home button working)
  $(cmd --ip 192.168.1.50 --update)
      update FluidTV to the newest release (checked against the release signature)
  $(cmd --ip 192.168.1.50 --apk FluidTV-arm64-v8a.apk)
      install a build from a file
  --yes  don't ask (install the newest release where FluidTV is missing)

More: https://github.com/$REPO/blob/main/docs/adb.md
USAGE
}

addr=""; serial="${FLUIDTV_ADB_SERIAL:-}"; all=0; replace=0; undo=0; apk=""; yes=0; pick_only=0; update=0; restart_only=0
while [[ $# -gt 0 ]]; do
  case "$1" in
    -h|--help) usage; exit 0 ;;
    --ip) addr="${2:?--ip needs the TV address}"; shift 2 ;;
    --serial|-s) serial="${2:?--serial needs a device name from adb devices}"; shift 2 ;;
    --all) all=1; shift ;;
    --replace) replace=1; shift ;;
    --undo) undo=1; shift ;;
    --install|--apk) apk="${2:?--apk needs an APK file}"; shift 2 ;;
    --update) update=1; shift ;;
    --restart) restart_only=1; shift ;;
    --yes|-y) yes=1; shift ;;
    --pick-only) pick_only=1; shift ;; # prints the devices it would set up, then stops (for tests)
    -) shift ;;                        # older spelling of "use what's connected"
    -*) stop "Unknown option $1. To see the options, paste this:
    $(cmd --help)" ;;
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
ADB="${FLUIDTV_ADB_BIN:-$(find_adb)}"
[[ -n "$ADB" ]] || stop "adb isn't installed. Install it with this command, then run this again:
    $(install_hint)"

# ---------------------------------------------------------------- finding the TV on the network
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
  if "$ADB" mdns check </dev/null >/dev/null 2>&1; then
    while read -r _ kind hp; do [[ "$kind" == _adb-tls-connect* && -n "$hp" ]] && found+=("$hp"); done < <("$ADB" mdns services </dev/null 2>/dev/null || true)
  fi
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

# Wireless debugging (Android 11+): pair once with the 6-digit code the TV shows. Prints the address to connect to.
wireless() {
  say "" >&2
  say "${B}On the TV:${N} Settings › System › Developer options › Wireless debugging: turn it on, then pick ${B}Pair device with pairing code${N}." >&2
  say "The TV shows an IP address and port (like 192.168.1.50:37123) and a 6-digit code." >&2
  local hp code out a
  hp="$(ask "Type the IP address and port from that box: ")"
  code="$(ask "Type the 6-digit code: ")"
  out="$("$ADB" pair "$hp" "$code" </dev/null 2>&1 || true)"
  [[ "$out" == *"Successfully paired"* ]] || stop "Pairing didn't work ($out). Open Pair device with pairing code again on the TV and type the new numbers."
  ok "Paired" >&2
  say "Now go back one screen on the TV: under Wireless debugging it shows ${B}IP address & Port${N} (a different port)." >&2
  a="$(ask "Type that IP address and port: ")"
  [[ "$a" == *:* ]] || stop "That needs the port too, like 192.168.1.50:41234. Run this again."
  echo "$a"
}

# connect ADDRESS: adb connect, explained in plain words when it fails. Prints the device's name.
connect() {
  local a="$1" out
  [[ "$a" == *:* ]] || a="$a:5555"
  say "${B}Connecting to ${a%:5555}…${N}" >&2
  out="$("$ADB" connect "$a" </dev/null 2>&1 || true)"
  case "$out" in
    *"connected to"*) echo "$a" ;;
    *refused*) stop "${a%:5555} refused the connection: Network debugging is off. On the TV: Settings › System › Developer options › Network debugging (turn it on), then run this again." ;;
    *"No route"*|*"timed out"*|*unreachable*) stop "Can't reach ${a%:5555}. Check the address ($where_ip) and that the computer is on the same Wi-Fi." ;;
    *) stop "Couldn't connect to ${a%:5555} ($out). Check Network debugging is on, then run this again." ;;
  esac
}

# A new device: from the network scan, by address, or by Wireless debugging. Prints its name.
new_device() {
  local net tvs=() t a i n
  if [[ -z "${FLUIDTV_NO_SCAN:-}" ]] && [[ "$(my_ip)" =~ ^([0-9]+\.[0-9]+\.[0-9]+)\.[0-9]+$ ]]; then
    net="${BASH_REMATCH[1]}"
    say "${B}Looking for your TV on the network ($net.x)…${N}" >&2
    while IFS= read -r t; do [[ -n "$t" ]] && tvs+=("$t"); done < <(scan "$net")
  fi
  if (( ${#tvs[@]} == 1 )); then
    ok "Found a TV at ${tvs[0]}" >&2; connect "${tvs[0]}"; return
  elif (( ${#tvs[@]} > 1 )); then
    say "These allow debugging:" >&2
    for i in "${!tvs[@]}"; do say "  $((i + 1)). ${tvs[$i]}" >&2; done
    n="$(ask "Which one is your TV? [1-${#tvs[@]}] ")"
    if [[ "$n" =~ ^[0-9]+$ ]] && (( n >= 1 && n <= ${#tvs[@]} )); then connect "${tvs[$((n - 1))]}"; return; fi
  else
    note "Didn't find the TV by itself: Network debugging is probably still off on the TV (docs/adb.md, steps 1 and 2)." >&2
  fi
  say "  • If the TV's Developer options has ${B}Wireless debugging${N} instead of Network debugging, type ${B}w${N}." >&2
  say "  • Otherwise type the TV's IP address. $where_ip" >&2
  a="$(ask "IP address (for example 192.168.1.50), or w: ")"
  [[ -n "$a" ]] || stop "No address typed. Run this again when you have the TV's IP address."
  if [[ "$a" == [wW] ]]; then a="$(wireless)"; fi
  connect "$a"
}

# ---------------------------------------------------------------- picking devices
# Every adb call reads from /dev/null: piped into bash ("curl … | bash"), adb would otherwise
# swallow the rest of this script from standard input and it would stop half way.
model() { "$ADB" -s "$1" shell getprop ro.product.model </dev/null 2>/dev/null | tr -d '\r'; }
# Devices adb already knows, ready or waiting for "Allow" (one name per line).
# The same TV connected twice (Network debugging on 5555 and Wireless debugging on another port)
# is listed once, by its 5555 name.
connected() {
  "$ADB" devices </dev/null 2>/dev/null | awk 'NR > 1 && ($2 == "device" || $2 == "unauthorized") {print $1}' |
    awk '{n[NR] = $1; split($1, h, ":"); if ($1 ~ /:5555$/) main[h[1]] = 1}
         END {for (i = 1; i <= NR; i++) {split(n[i], h, ":"); if (n[i] ~ /:5555$/ || !(h[1] in main) || n[i] !~ /:/) print n[i]}}'
}
label() { local m; m="$(model "$1")"; [[ "$1" == emulator-* ]] && m="${m:-Emulator} (emulator)"; printf '%s (%s)' "${m:-Unknown model}" "$1"; }

say "${B}FluidTV ADB setup${N} ($SCRIPT_VERSION)" >&2
targets=()
if [[ -n "$serial" ]]; then
  targets=("$serial")
elif [[ -n "$addr" ]]; then
  targets=("$(connect "$addr")") || exit 1
else
  devs=(); while IFS= read -r d; do [[ -n "$d" ]] && devs+=("$d"); done < <(connected)
  if (( all )); then
    (( ${#devs[@]} )) || stop "No devices are connected. To find the TV instead, paste this:
    $(cmd "")"
    targets=("${devs[@]}")
  else
    # Emulators only count when nothing else is connected.
    tvs=(); for d in "${devs[@]}"; do [[ "$d" != emulator-* ]] && tvs+=("$d"); done
    (( ${#tvs[@]} )) || tvs=("${devs[@]}")
    if (( ${#tvs[@]} == 1 )); then
      targets=("${tvs[0]}")
    elif (( ${#tvs[@]} > 1 )); then
      say "More than one device is connected to this computer:" >&2
      for i in "${!devs[@]}"; do say "  $((i + 1)). $(label "${devs[$i]}")" >&2; done
      say "  a. All of them" >&2
      say "  n. Connect another one by its IP address" >&2
      n="$(ask "Which one is your TV? [1-${#devs[@]}, a or n] ")"
      case "$n" in
        a|A) targets=("${devs[@]}") ;;
        n|N) targets=("$(new_device)") || exit 1 ;;
        *) if [[ "$n" =~ ^[0-9]+$ ]] && (( n >= 1 && n <= ${#devs[@]} )); then targets=("${devs[$((n - 1))]}")
           else stop "That isn't one of the choices. Run this again."; fi ;;
      esac
    else
      targets=("$(new_device)") || exit 1
    fi
  fi
fi
if (( pick_only )); then printf '%s\n' "${targets[@]}"; (( replace )) && echo "+replace"; (( undo )) && echo "+undo"; (( update )) && echo "+update"; (( restart_only )) && echo "+restart"; exit 0; fi

# ---------------------------------------------------------------- setting one device up
# Friendly names for what people recognise; anything else is shown by its Android name.
pname() {
  case "$1" in
    *POST_NOTIFICATIONS) echo "Show notifications" ;;
    *BLUETOOTH_CONNECT|*BLUETOOTH_SCAN) echo "Nearby devices (Bluetooth)" ;;
    *READ_MEDIA_VISUAL_USER_SELECTED) echo "Photos and videos you pick" ;;
    *READ_MEDIA_IMAGES) echo "Photos" ;; *READ_MEDIA_VIDEO) echo "Videos" ;; *READ_MEDIA_AUDIO) echo "Music and audio" ;;
    *READ_EXTERNAL_STORAGE|*WRITE_EXTERNAL_STORAGE) echo "Files and storage" ;;
    *ACCESS_FINE_LOCATION|*ACCESS_COARSE_LOCATION) echo "Location (local weather)" ;;
    *RECORD_AUDIO) echo "Microphone (voice search)" ;;
    *READ_CALENDAR) echo "Calendar" ;;
    *NEARBY_WIFI_DEVICES) echo "Nearby Wi-Fi devices" ;;
    *) echo "${1##*.}" ;;
  esac
}

# The release key's fingerprint: SHA256SUMS must be signed by it (when gpg is on this computer).
RELEASE_FPR="4C91C21A61E0B3EA1EF922299374D3E31E707A2F"
# fetch_release ABI DIR: downloads the newest APK for this ABI into DIR, checks it against the
# release's SHA256SUMS (and that file against the release signature). Prints the file's path.
fetch_release() {
  local abi="$1" dir="$2" f base want got
  case "$abi" in arm64-v8a) f="FluidTV-arm64-v8a.apk" ;; armeabi*) f="FluidTV-armeabi-v7a.apk" ;; x86_64) f="FluidTV-x86_64.apk" ;; *) f="FluidTV-universal.apk" ;; esac
  base="https://github.com/$REPO/releases/latest/download"
  say "Downloading the newest $f…" >&2
  curl -fsSL -o "$dir/$f" "$base/$f" && curl -fsSL -o "$dir/SHA256SUMS" "$base/SHA256SUMS" ||
    { bad "Couldn't download FluidTV. Check the computer is online, then run this again." >&2; return 1; }
  if command -v gpg >/dev/null; then
    local g="$dir/gnupg"; mkdir -p "$g"; chmod 700 "$g"
    if curl -fsSL -o "$dir/SHA256SUMS.asc" "$base/SHA256SUMS.asc" && curl -fsSL -o "$dir/key.asc" "$base/release-key.asc" &&
       gpg --homedir "$g" --batch --quiet --import "$dir/key.asc" 2>/dev/null &&
       [[ "$(gpg --homedir "$g" --batch --status-fd 1 --verify "$dir/SHA256SUMS.asc" "$dir/SHA256SUMS" 2>/dev/null)" == *"VALIDSIG $RELEASE_FPR"* ]]; then
      ok "Release signature checked" >&2
    else
      bad "The release list isn't signed by the FluidTV release key, so nothing was installed." >&2; return 1
    fi
  else
    note "gpg isn't installed, so only the checksum was checked (not the release signature)." >&2
  fi
  want="$(awk -v f="$f" '$2 == f || $2 == "*"f {print $1}' "$dir/SHA256SUMS")"
  got="$( (sha256sum "$dir/$f" 2>/dev/null || shasum -a 256 "$dir/$f") | awk '{print $1}')"
  [[ -n "$want" && "$want" == "$got" ]] || { bad "The download doesn't match its checksum, so it wasn't installed. Run this again later." >&2; return 1; }
  echo "$dir/$f"
}

setup_device() {
  local S="$1" pkg sdk ver mdl st i fails=0
  a() { "$ADB" -s "$S" "$@" </dev/null; }
  sh() { "$ADB" -s "$S" shell "$@" </dev/null 2>/dev/null | tr -d '\r'; }
  has() { local p="$1" _k; shift; for _k in 1 2 3 4 5; do [[ "$(sh "$@")" == *"$p"* ]] && return 0; sleep 0.6; done; return 1; }
  # Restart FluidTV so new permissions and settings take effect (Android applies some only at start).
  # Android 14 switches an app's Accessibility service off when the app is force-stopped, so it's
  # put back right after (otherwise Home stops opening FluidTV).
  restart_fluidtv() {
    local en on
    en="$(sh settings get secure enabled_accessibility_services)"; on="$(sh settings get secure accessibility_enabled)"
    sh am force-stop "$pkg"
    if [[ -n "$en" && "$en" != null ]]; then sh settings put secure enabled_accessibility_services "$en"; sh settings put secure accessibility_enabled "${on:-1}"; fi
    sh am start -n "$pkg/io.github.lin8x.fluidtv.MainActivity" >/dev/null
    local _k; for _k in 1 2 3 4 5 6; do sleep 0.5; [[ -n "$(sh pidof "$pkg")" ]] && return 0; done; return 1
  }
  local total=0 failed_names=()
  # check "Plain name" "what to do if it fails" COMMAND…: runs a read-back check, prints ✓ or ✗.
  check() {
    local name="$1" fix="$2"; shift 2; total=$((total + 1))
    if "$@"; then ok "$name"; return 0; fi
    fails=$((fails + 1)); failed_names+=("$name"); bad "$name${fix:+: $fix}"; return 1
  }

  st="$(a get-state 2>/dev/null || true)"
  if [[ "$st" != device ]]; then
    say ""
    say "${B}Now look at the TV ($S).${N} A box appears: \"Allow debugging?\" (or \"Allow network debugging?\")."
    say "Pick ${B}Always allow from this computer${N}, then ${B}OK${N} (or Allow)."
    for i in $(seq 60 -1 1); do
      [[ "$(a get-state 2>/dev/null)" == device ]] && break
      printf '\r  Waiting for you to press OK on the TV… %2ds ' "$i"; sleep 1
    done
    printf '\r%60s\r' ""
    if [[ "$(a get-state 2>/dev/null)" != device ]]; then
      bad "$S didn't allow it in time. Run this again and press OK on the TV when the box shows. (No box? Turn Network debugging off and on again on the TV.)"
      return 1
    fi
  fi
  mdl="$(sh getprop ro.product.model)"; ver="$(sh getprop ro.build.version.release)"; sdk="$(sh getprop ro.build.version.sdk)"; sdk="${sdk:-0}"
  say ""
  say "${B}Using: ${mdl:-this device} ($S)${N}, Android $ver"

  # FluidTV itself: from a file, already there, or the newest release.
  if [[ -n "$apk" ]]; then
    [[ -f "$apk" ]] || { bad "There's no file called $apk. Check the name and run this again."; return 1; }
    a install -r "$apk" >/dev/null && ok "Installed $(basename "$apk")" || { bad "Couldn't install $(basename "$apk")"; return 1; }
  fi
  pkg=""; for p in "$APP_ID" "$APP_ID.debug"; do [[ -n "$(sh pm path "$p")" ]] && { pkg="$p"; break; }; done
  if [[ -z "$pkg" || "$update" == 1 ]]; then
    local tmp file yn
    if [[ -z "$pkg" ]]; then
      yn="$(ask "FluidTV isn't on $S yet. Download the newest from GitHub and install it? [Y/n] ")"
      [[ "$yn" =~ ^[Nn] ]] && { bad "FluidTV isn't installed on $S (docs/installation.md)"; return 1; }
    fi
    tmp="$(mktemp -d)"
    file="$(fetch_release "$(sh getprop ro.product.cpu.abi)" "$tmp")" || { rm -rf "$tmp"; return 1; }
    [[ "$pkg" == "$APP_ID.debug" ]] && note "This TV runs a debug build; the release installs next to it."
    a install -r "$file" >/dev/null || { rm -rf "$tmp"; bad "Couldn't install FluidTV on $S. Make sure there's free space, then run this again."; return 1; }
    rm -rf "$tmp"; pkg="$APP_ID"
    restart_fluidtv
    ok "FluidTV $(sh dumpsys package "$pkg" | grep -m1 versionName | sed 's/.*versionName=//') installed"
  fi

  if (( restart_only )); then
    # FluidTV frozen or acting up: restart it (keeping Accessibility on) and check Home still works.
    check "FluidTV restarted" "unplug the TV for 10 seconds, then run this again" restart_fluidtv
    return 0
  fi

  if (( undo )); then
    for p in "$LAUNCHER" "$WRAITH"; do [[ -n "$(sh pm list packages "$p")" ]] && sh pm enable "$p" >/dev/null; done
    sh cmd package set-home-activity "$LAUNCHER/.home.HomeActivity" >/dev/null
    sh am force-stop "$pkg"   # Accessibility was turned off just above anyway
    sh am start -a android.intent.action.MAIN -c android.intent.category.HOME -p "$LAUNCHER" >/dev/null
    if [[ -z "$(sh pm list packages "$LAUNCHER")" ]]; then skip "No Google TV launcher on $S: nothing to give back"
    elif [[ -n "$(sh pm list packages -e "$LAUNCHER")" ]]; then ok "Google TV's home is back on $S (FluidTV is still in your apps)"
    else bad "Google TV's launcher is still off on $S: restart the TV and run this again"; return 1; fi
    return 0
  fi

  # What the app asks for, straight from its manifest as installed.
  home_is_fluidtv() { local _k; for _k in 1 2 3; do [[ "$(sh cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -n1)" == "$pkg/"* ]] && return 0; sleep 0.6; done; return 1; }
  front_is_fluidtv() {
    local _k top
    for _k in 1 2 3 4 5; do
      sleep 0.7
      top="$(sh dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" | head -n1)"
      [[ "$top" == *"$pkg/"* ]] && return 0
    done
    return 1
  }
  local dump req
  dump="$(sh dumpsys package "$pkg")"
  req="$(awk '/requested permissions:/{f=1;next} f && !/^ +[a-z]+\.[A-Za-z_.]+/{f=0} f{sub(/^ +/,""); sub(/[: ].*/,""); print}' <<<"$dump" | sort -u)"
  wants() { grep -qx "android.permission.$1" <<<"$req"; }
  granted() { grep -q "$1: granted=true" <<<"$(sh dumpsys package "$pkg")"; }

  say "Setting FluidTV up…"
  # Special access, through appops: each only where Android has it and the app asks for it.
  if (( sdk >= 33 )); then
    sh appops set "$pkg" ACCESS_RESTRICTED_SETTINGS allow
    check "Android's \"Restricted setting\" block lifted" "restart the TV and run this again" has allow appops get "$pkg" ACCESS_RESTRICTED_SETTINGS
  else skip "Restricted setting block: not needed before Android 13"; fi

  local svc cur new
  svc="$pkg/io.github.lin8x.fluidtv.service.HomeService"
  cur="$(sh settings get secure enabled_accessibility_services)"
  if [[ "$cur" == null || -z "$cur" ]]; then new="$svc"; elif [[ "$cur" == *"$svc"* ]]; then new="$cur"; else new="$cur:$svc"; fi
  sh settings put secure enabled_accessibility_services "$new"; sh settings put secure accessibility_enabled 1
  check "Accessibility: the Home button and phone remote" "restart the TV and run this again" has "$svc" settings get secure enabled_accessibility_services

  sh cmd notification allow_listener "$pkg/io.github.lin8x.fluidtv.service.NotifListener"
  check "Notification access" "turn it on in FluidTV › Settings › System › Permissions" has "$pkg/" settings get secure enabled_notification_listeners

  appop() { # appop PERMISSION OP "Plain name" [min sdk]
    if ! wants "$1"; then return; fi
    if (( sdk < ${4:-0} )); then skip "$3: not on Android $ver"; return; fi
    sh appops set "$pkg" "$2" allow
    check "$3" "restart the TV and run this again" has allow appops get "$pkg" "$2"
  }
  appop PACKAGE_USAGE_STATS GET_USAGE_STATS "Usage access (Continue row)"
  appop SYSTEM_ALERT_WINDOW SYSTEM_ALERT_WINDOW "Display over other apps (pop-ups)"
  appop REQUEST_INSTALL_PACKAGES REQUEST_INSTALL_PACKAGES "Install unknown apps (updates)" 26
  appop MANAGE_EXTERNAL_STORAGE MANAGE_EXTERNAL_STORAGE "All files access (the Files app)" 30

  # Runtime permissions: whatever the manifest asks for that Android grants with pm grant.
  local perm out shown=""
  for perm in $req; do
    [[ "$perm" == android.permission.* ]] || continue
    case "$perm" in *.PACKAGE_USAGE_STATS|*.SYSTEM_ALERT_WINDOW|*.REQUEST_INSTALL_PACKAGES|*.MANAGE_EXTERNAL_STORAGE) continue ;; esac # done above
    out="$(a shell pm grant "$pkg" "$perm" 2>&1 | tr -d '\r')"
    case "$out" in
      "") ;;
      *"not a changeable permission type"*|*"is not a changeable"*|*"has not requested"*) continue ;; # not a runtime permission
      *"Unknown permission"*|*"doesn't exist"*) [[ "$shown" == *"$(pname "$perm")"* ]] || skip "$(pname "$perm"): not on Android $ver"; shown+="|$(pname "$perm")"; continue ;;
      *) continue ;;
    esac
    [[ "$shown" == *"|$(pname "$perm")"* ]] && continue
    shown+="|$(pname "$perm")"
    check "$(pname "$perm")" "allow it in FluidTV › Settings › System › Permissions" granted "$perm"
  done

  # No battery optimisation, so background sync and the server link keep running.
  sh dumpsys deviceidle whitelist "+$pkg" >/dev/null
  check "No battery optimisation" "" has "$pkg" dumpsys deviceidle whitelist

  # Home. With --replace: Google TV's launcher and its stand-in off, FluidTV as Android's home app.
  sh cmd package set-home-activity "$pkg/io.github.lin8x.fluidtv.MainActivity" >/dev/null
  if (( replace )); then
    for p in "$LAUNCHER" "$WRAITH"; do [[ -n "$(sh pm list packages "$p")" ]] && sh pm disable-user --user 0 "$p" >/dev/null; done
    sh cmd package set-home-activity "$pkg/io.github.lin8x.fluidtv.MainActivity" >/dev/null
    check "Android's home app is FluidTV" "run the undo command below, restart the TV, then this again" home_is_fluidtv
  fi
  # Restart FluidTV so everything granted above takes effect, then test Home for real.
  check "FluidTV restarted" "open FluidTV from your apps" restart_fluidtv
  # Then the real test: press Home and see what comes to the front.
  sh am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n com.android.tv.settings/.MainSettings >/dev/null 2>&1 || true
  sleep 1.5
  sh input keyevent KEYCODE_HOME
  if check "Home opens FluidTV (tested)" "$( (( replace )) || echo "to make it certain, run the --replace command below")" front_is_fluidtv; then :
  elif (( ! replace )) && [[ -n "$(sh pm list packages -e "$LAUNCHER")" ]]; then
    say "    Google TV kept Home. To make FluidTV the only Home app, paste this:"
    say "    ${B}$(cmd "$(for_dev "$S")" --replace)${N}"
  fi

  sh am start -n "$pkg/io.github.lin8x.fluidtv.MainActivity" >/dev/null
  say ""
  if (( fails )); then
    bad "$fails of $total need attention on $S: $(IFS=,; echo "${failed_names[*]}" | sed 's/,/, /g')"
    return 1
  fi
  ok "All $total checks passed on $S"
  return 0
}

rc=0
for t in "${targets[@]}"; do setup_device "$t" || rc=1; done
# Always, at the end: the full commands for the things people come back for (a flag given to bash
# instead of the script, as in "| bash --replace", never reaches it).
d="$(for_dev "${targets[0]}")"
say ""
say "Other things you can do (copy the whole line):"
say "  Make Home always open FluidTV:   $(cmd "$d" --replace)"
say "  Give Home back to Google TV:     $(cmd "$d" --undo)"
say "  FluidTV frozen? Restart it:      $(cmd "$d" --restart)"
say "  Update FluidTV:                  $(cmd "$d" --update)"
(( ${#targets[@]} > 1 )) || say "  Set up every connected device:   $(cmd --all)"
say ""
(( rc )) && stop "Not everything worked; the lines with ✗ say what. Run this again after fixing it."
say "${G}${B}Done. Press Home on your remote.${N}"
