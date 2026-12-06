#!/usr/bin/env bash
# Try FluidTV on your PC first, in an Android TV emulator set up like an onn 4K box.
#
#   ./scripts/emulator.sh                 create the emulator once, start it, install FluidTV, open it
#   ./scripts/emulator.sh --fresh         same, but clear FluidTV's data first: the first-run setup again
#   ./scripts/emulator.sh --wipe          start the emulator from a factory-reset state (all apps and data gone)
#   ./scripts/emulator.sh --restricted    make Android treat FluidTV like an app installed from a USB
#                                         drive or browser, so Accessibility shows "Restricted setting"
#   ./scripts/emulator.sh --stop          shut the emulator down
#
# More options (combine freely):
#   --api 34|36       Google TV 14 (default, like the onn 4K Pro) or Google TV 16
#   --ram 1024|2048   memory in MB (default 2048, like the onn 4K; 1024 for the smallest boxes)
#   --release         install a release build (minified, signed with the debug key) instead of debug
#   --apk FILE        install this APK instead of building one
#   --no-install      only start the emulator
#   --headless        no window (for scripts and CI)
#
# The emulator is called fluidtv_tv<api>_<ram>. Its keyboard works like a remote: arrows, Enter = OK,
# Esc = Back, Home = Home, and F2 (or the ⋮ panel) = Menu. Use ./scripts/dev.sh android to stream logs.
# Needs the Android SDK (./scripts/setup.sh) and hardware virtualization (KVM on Linux).
. "$(dirname "$0")/_lib.sh"

api=34; ram=2048; fresh=0; wipe=0; restricted=0; stop=0; release=0; apk=""; install=1; headless=0
while [[ $# -gt 0 ]]; do
  case "$1" in
    -h|--help) usage; exit 0 ;;
    --api) api="${2:?}"; shift 2 ;;
    --ram) ram="${2:?}"; shift 2 ;;
    --fresh) fresh=1; shift ;;
    --wipe) wipe=1; shift ;;
    --restricted) restricted=1; shift ;;
    --stop) stop=1; shift ;;
    --release) release=1; shift ;;
    --apk) apk="${2:?}"; shift 2 ;;
    --no-install) install=0; shift ;;
    --headless) headless=1; shift ;;
    *) die "Unknown option $1 (see --help)" ;;
  esac
done

sdk="$(sdk_dir)"; adb="$(adb_bin)"
sdkm="$sdk/cmdline-tools/latest/bin/sdkmanager"; avdm="$sdk/cmdline-tools/latest/bin/avdmanager"; emu="$sdk/emulator/emulator"
[[ -x "$adb" ]] || die "adb not found; run ./scripts/setup.sh"

if (( stop )); then
  for s in $("$adb" devices | awk '/^emulator-/ {print $1}'); do run "$adb" -s "$s" emu kill || true; done
  ok "Emulator stopped"; exit 0
fi

case "$api" in
  34) img="system-images;android-34;google-tv;x86" ;;
  36) img="system-images;android-36;google-tv;x86_64" ;;
  *) die "--api takes 34 or 36" ;;
esac
[[ "$ram" =~ ^[0-9]+$ && "$ram" -ge 1024 ]] || die "--ram takes a number of MB, at least 1024"
name="fluidtv_tv${api}_${ram}"

step "Tools"
[[ -x "$sdkm" && -x "$avdm" ]] || die "Android command-line tools missing; run ./scripts/setup.sh"
[[ -x "$emu" ]] || { run "$sdkm" --install emulator >/dev/null; }
if [[ "$(uname -s)" == Linux && ! -w /dev/kvm ]]; then
  warn "/dev/kvm isn't usable, so the emulator will be very slow. Add yourself to the kvm group: sudo usermod -aG kvm \$USER"
fi
imgdir="$sdk/$(tr ';' '/' <<<"$img")"
if [[ ! -d "$imgdir" ]]; then
  step "Downloading the Google TV $api system image (about 1 GB, once)"
  yes | run "$sdkm" --install "$img" >/dev/null
fi
ok "$img"

if ! "$emu" -list-avds 2>/dev/null | grep -qx "$name"; then
  step "Creating the emulator $name"
  echo no | run "$avdm" create avd -n "$name" -k "$img" -d tv_1080p >/dev/null 2>&1
  cfg="$HOME/.android/avd/$name.avd/config.ini"
  # A 1080p TV with the onn's memory, a remote-style keyboard, no camera or GPS.
  sed -i.bak -E '/^(hw\.ramSize|hw\.keyboard|hw\.dPad|disk\.dataPartition\.size|hw\.camera\.back|hw\.camera\.front|hw\.gps|vm\.heapSize)=/d' "$cfg"
  cat >>"$cfg" <<EOF
hw.ramSize=$ram
vm.heapSize=192
hw.keyboard=yes
hw.dPad=yes
disk.dataPartition.size=4G
hw.camera.back=none
hw.camera.front=none
hw.gps=no
EOF
  rm -f "$cfg.bak"
fi
ok "Emulator $name (${ram} MB, 1920×1080, Google TV $api)"

serial="$("$adb" devices | awk '/^emulator-/ && $2=="device" {print $1; exit}')"
if [[ -n "$serial" ]] && (( wipe )); then run "$adb" -s "$serial" emu kill || true; sleep 3; serial=""; fi
if [[ -z "$serial" ]]; then
  step "Starting it"
  args=(-avd "$name" -no-snapshot-save -no-boot-anim -netdelay none -netspeed full)
  (( wipe )) && args+=(-wipe-data)
  (( headless )) && args+=(-no-window -no-audio)
  log="$ROOT/build/emulator-$name.log"; mkdir -p "$ROOT/build"
  nohup "$emu" "${args[@]}" >"$log" 2>&1 &
  "$adb" wait-for-device
  serial="$("$adb" devices | awk '/^emulator-/ {print $1; exit}')"
  for _ in $(seq 1 180); do [[ "$("$adb" -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]] && break; sleep 2; done
  [[ "$("$adb" -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]] || die "The emulator didn't finish starting; see $log"
  # Skip Google TV's own sign-in screen: FluidTV doesn't need a Google account.
  "$adb" -s "$serial" shell settings put secure user_setup_complete 1 >/dev/null 2>&1 || true
  "$adb" -s "$serial" shell settings put global device_provisioned 1 >/dev/null 2>&1 || true
fi
ok "Running as $serial"
a() { "$adb" -s "$serial" "$@"; }

(( install )) || exit 0
pkg="$APP_ID.debug"
if [[ -n "$apk" ]]; then
  [[ -f "$apk" ]] || die "No such file: $apk"
  pkg="$(aapt2_dump=$("$(build_tool aapt2)" dump packagename "$apk" 2>/dev/null) && echo "$aapt2_dump" || echo "$APP_ID")"
elif (( release )); then
  step "Building a release APK"
  run ./gradlew --console=plain -q assembleRelease
  abi="$(a shell getprop ro.product.cpu.abi | tr -d '\r')"
  src="app/build/outputs/apk/release/app-$abi-release-unsigned.apk"; [[ -f "$src" ]] || src=app/build/outputs/apk/release/app-universal-release-unsigned.apk
  apk="build/fluidtv-emulator-release.apk"
  "$(build_tool zipalign)" -f 4 "$src" build/fluidtv-aligned.apk
  "$(build_tool apksigner)" sign --ks "$HOME/.android/debug.keystore" --ks-pass pass:android --out "$apk" build/fluidtv-aligned.apk
  pkg="$APP_ID"
else
  step "Building a debug APK"
  run ./gradlew --console=plain -q assembleDebug
  abi="$(a shell getprop ro.product.cpu.abi | tr -d '\r')"
  apk="app/build/outputs/apk/debug/app-$abi-debug.apk"; [[ -f "$apk" ]] || apk=app/build/outputs/apk/debug/app-universal-debug.apk
fi
step "Installing $(basename "$apk")"
run a install -r -g "$apk" >/dev/null
if (( fresh )); then run a shell pm clear "$pkg" >/dev/null; ok "FluidTV's data cleared: the first-run setup starts"; fi
if (( restricted )); then
  # What Android does to apps installed from a file manager or browser on Android 13 and newer.
  run a shell appops set "$pkg" ACCESS_RESTRICTED_SETTINGS deny
  run a shell settings put secure enabled_accessibility_services null
  # An adb install isn't a file install, so tell the debug build to act like one (it then shows the fix).
  a shell setprop debug.fluidtv.sideloaded 1
  ok "Accessibility for FluidTV is now blocked like a USB install; undo with: ./scripts/adb-setup.sh -"
fi
run a shell am start -n "$pkg/$APP_ID.MainActivity" >/dev/null
ok "FluidTV is open. Remote keys: arrows, Enter = OK, Esc = Back, Home. Logs: ./scripts/dev.sh android"
