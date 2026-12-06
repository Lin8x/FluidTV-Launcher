#!/usr/bin/env bash
# Sets FluidTV up on a TV from your computer, over the network, in one go.
#
#   ./scripts/adb-setup.sh 192.168.1.50            the TV's address (Settings › Network on the TV)
#   ./scripts/adb-setup.sh 192.168.1.50 --replace  also turn Google TV's own home screen off, so Home
#                                                  always opens FluidTV (the "ADB way")
#   ./scripts/adb-setup.sh 192.168.1.50 --undo     give Home back to Google TV and turn its home screen on
#   ./scripts/adb-setup.sh --install FILE.apk 192.168.1.50   install or update FluidTV first
#
# It fixes what a sideloaded FluidTV can't do by itself on Android 13+ ("Restricted setting":
# Accessibility switches itself off), and grants what some boxes hide:
#   1. allows restricted settings for FluidTV
#   2. turns on FluidTV's Accessibility service (the Home button, Back and Home from the phone remote)
#   3. usage access (Continue row), notification access, all files access (the Files app)
#   4. with --replace: FluidTV as the home activity, and Google TV's launcher turned off
# Turn on the TV's Developer options first: Settings › System › About, press OK on "Android TV OS
# build" 7 times, then Settings › System › Developer options › USB debugging (and Network debugging).
# Accept the "Allow USB debugging?" prompt on the TV the first time. Use "-" as the address for a
# TV or emulator that is already connected.
. "$(dirname "$0")/_lib.sh"

addr=""; replace=0; undo=0; apk=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    -h|--help) usage; exit 0 ;;
    --replace) replace=1; shift ;;
    --undo) undo=1; shift ;;
    --install) apk="${2:?--install needs an APK file}"; shift 2 ;;
    -) addr="-"; shift ;;
    -*) die "Unknown option $1 (see --help)" ;;
    *) addr="$1"; shift ;;
  esac
done
[[ -n "$addr" ]] || die "Give the TV's address, like ./scripts/adb-setup.sh 192.168.1.50 (see --help)"
adb="$(adb_bin)"; [[ -x "$adb" ]] || die "adb not found. Install Android platform-tools, or run ./scripts/setup.sh"

if [[ "$addr" != "-" ]]; then
  [[ "$addr" == *:* ]] || addr="$addr:5555"
  step "Connecting to $addr"
  out="$("$adb" connect "$addr" 2>&1 || true)"; echo "  $out"
  [[ "$out" == *"connected"* && "$out" != *"failed"* && "$out" != *"unable"* ]] || die "Couldn't connect. Is Network debugging on, and the address right?"
  export ANDROID_SERIAL="$addr"
fi
for _ in $(seq 1 30); do st="$("$adb" get-state 2>/dev/null || true)"; [[ "$st" == device ]] && break
  [[ "$st" == unauthorized ]] && warn "Accept \"Allow USB debugging?\" on the TV (tick Always allow)"; sleep 2; done
[[ "$("$adb" get-state 2>/dev/null)" == device ]] || die "The TV didn't allow the connection."
sh() { "$adb" shell "$@"; }
ok "Connected: $(sh getprop ro.product.model | tr -d '\r'), Android $(sh getprop ro.build.version.release | tr -d '\r')"

if [[ -n "$apk" ]]; then
  [[ -f "$apk" ]] || die "No such file: $apk"
  step "Installing $(basename "$apk")"; run "$adb" install -r "$apk" >/dev/null; ok "Installed"
fi

# The release app, or the debug build if that's the one on the TV.
pkg=""; for p in "$APP_ID" "$APP_ID.debug"; do sh pm path "$p" >/dev/null 2>&1 && { pkg="$p"; break; }; done
[[ -n "$pkg" ]] || die "FluidTV isn't installed on this TV. Add --install FluidTV-armeabi-v7a.apk (or the APK for your TV)."
launcher="com.google.android.apps.tv.launcherx"

if (( undo )); then
  step "Giving Home back to the TV"
  sh pm enable "$launcher" >/dev/null 2>&1 || true
  sh cmd package set-home-activity "$launcher/.home.HomeActivity" >/dev/null 2>&1 || true
  sh settings put secure enabled_accessibility_services null >/dev/null
  sh am start -a android.intent.action.MAIN -c android.intent.category.HOME -p "$launcher" >/dev/null 2>&1 || true
  ok "Google TV's home screen is back. FluidTV is still installed; open it from your apps."
  exit 0
fi

step "Setting up $pkg"
sdk="$(sh getprop ro.build.version.sdk | tr -d '\r')"
if (( sdk >= 33 )); then sh appops set "$pkg" ACCESS_RESTRICTED_SETTINGS allow; ok "Restricted settings allowed"; fi
svc="$pkg/io.github.lin8x.fluidtv.service.HomeService"
cur="$(sh settings get secure enabled_accessibility_services | tr -d '\r')"
[[ "$cur" == null || -z "$cur" ]] && new="$svc" || { [[ "$cur" == *"$svc"* ]] && new="$cur" || new="$cur:$svc"; }
sh settings put secure enabled_accessibility_services "$new"
sh settings put secure accessibility_enabled 1
ok "Accessibility on (Home button, phone remote Back and Home, screenshots)"
sh appops set "$pkg" GET_USAGE_STATS allow && ok "Usage access (Continue row)"
sh cmd notification allow_listener "$pkg/io.github.lin8x.fluidtv.service.NotifListener" 2>/dev/null && ok "Notification access" || warn "Notification access: allow it in FluidTV › Settings › System › Permissions"
sh appops set "$pkg" MANAGE_EXTERNAL_STORAGE allow && ok "All files access (the Files app)"

if (( replace )); then
  step "Making Home always open FluidTV"
  sh cmd package set-home-activity "$pkg/io.github.lin8x.fluidtv.MainActivity" >/dev/null
  if sh pm list packages | grep -qx "package:$launcher"; then
    sh pm disable-user --user 0 "$launcher" >/dev/null && ok "Google TV's home screen turned off (undo: ./scripts/adb-setup.sh $addr --undo)"
  fi
fi

sh am start -n "$pkg/io.github.lin8x.fluidtv.MainActivity" >/dev/null 2>&1 || true
ok "Done. Press Home on the remote: FluidTV opens. Hold Home 5 seconds to get back to Google TV's own home."
