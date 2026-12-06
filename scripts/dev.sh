#!/usr/bin/env bash
# Day-to-day loop.
#
#   ./scripts/dev.sh [android]   build the debug APK, install it on the connected TV or emulator
#                                (adb), start it, and stream its log. Ctrl+C stops the log.
#   ./scripts/dev.sh server      run the server on :8686 and rebuild/restart it whenever a .go
#                                file changes (data in ./server/data)
. "$(dirname "$0")/_lib.sh"
what="${1:-android}"
case "$what" in
  -h|--help) usage; exit 0 ;;
  android)
    adb="$(adb_bin)"; [[ -x "$adb" ]] || die "adb not found; run ./scripts/setup.sh"
    [[ "$("$adb" devices | awk 'NR>1 && $2=="device"' | wc -l)" -ge 1 ]] || die "No device. Connect one: adb connect <TV address>:5555"
    run ./gradlew --console=plain -q assembleDebug
    abi="$("$adb" shell getprop ro.product.cpu.abi | tr -d '\r')"
    apk="app/build/outputs/apk/debug/app-$abi-debug.apk"; [[ -f "$apk" ]] || apk=app/build/outputs/apk/debug/app-universal-debug.apk
    run "$adb" install -r "$apk"
    run "$adb" shell am start -n "$APP_ID.debug/$APP_ID.MainActivity"
    sleep 2; pid="$("$adb" shell pidof "$APP_ID.debug" | tr -d '\r')"
    step "Log (pid $pid). Ctrl+C to stop."
    exec "$adb" logcat --pid="$pid" ;;
  server)
    have docker || die "Needs Docker"
    mkdir -p server/data
    step "Server on http://localhost:8686, reloading on changes"
    exec docker run --rm -it --name fluidtv-dev -p 8686:8686 -e FLUIDTV_MDNS=0 -e FLUIDTV_DATA=/data -v "$ROOT/server:/src" -v "$ROOT/server/data:/data" -v fluidtv-go-cache:/root/.cache -w /src "$GO_IMAGE" sh -c '
      sum() { cat *.go go.mod | md5sum; }
      while true; do
        s="$(sum)"; echo "› building"; go build -o /tmp/srv . && { /tmp/srv & pid=$!; }
        while [ "$(sum)" = "$s" ]; do sleep 1; done
        kill $pid 2>/dev/null; wait $pid 2>/dev/null
      done' ;;
  *) die "Unknown target: $what (android or server)" ;;
esac
