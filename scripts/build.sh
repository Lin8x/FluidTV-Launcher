#!/usr/bin/env bash
# Builds FluidTV into dist/ with the stable release file names.
#
#   ./scripts/build.sh [android|docker|server|all]   (default: android)
#   ./scripts/build.sh android --release              signed release APKs (needs the signing env:
#                                                     ANDROID_KEYSTORE_B64, ANDROID_KEYSTORE_PASSWORD,
#                                                     ANDROID_KEY_ALIAS); unsigned without it
#
#   android  APKs per ABI and universal: dist/FluidTV-<abi>.apk
#   server   static server binaries: dist/fluidtv-server-linux-{amd64,arm64}
#   docker   the server image, tagged fluidtv-server:<version> and :latest
. "$(dirname "$0")/_lib.sh"
what=android; kind=debug
for a in "$@"; do
  case "$a" in
    android|docker|server|all) what="$a" ;;
    --release) kind=release ;;
    -h|--help) usage; exit 0 ;;
    *) die "Unknown option: $a" ;;
  esac
done
v="$(version)"; mkdir -p dist

android() {
  step "Android $kind $v"
  local task=assembleDebug; [[ "$kind" == release ]] && task=assembleRelease
  run ./gradlew --console=plain -q "$task"
  for f in app/build/outputs/apk/"$kind"/*.apk; do
    local abi; abi="$(basename "$f" .apk | sed -E "s/^app-//; s/-$kind(-unsigned)?$//")"
    cp "$f" "dist/FluidTV-$abi.apk"
  done
  [[ "$kind" == release && -z "${ANDROID_KEYSTORE_B64:-}" ]] && warn "No signing key in the environment: these release APKs are unsigned."
  ok "$(ls dist/FluidTV-*.apk | wc -l | tr -d ' ') APKs in dist/"
}
server() {
  step "Server binaries $v"
  for arch in amd64 arm64; do
    go_run sh -c "CGO_ENABLED=0 GOOS=linux GOARCH=$arch go build -trimpath -ldflags='-s -w -X main.version=$v' -o /src/fluidtv-server-linux-$arch ."
    mv "server/fluidtv-server-linux-$arch" dist/
  done
  ok "dist/fluidtv-server-linux-{amd64,arm64}"
}
docker_img() {
  step "Server image $v"
  run docker build -q --build-arg "VERSION=$v" -t "fluidtv-server:$v" -t fluidtv-server:latest server >/dev/null
  ok "fluidtv-server:$v ($(docker image inspect "fluidtv-server:$v" --format '{{.Size}}' | awk '{printf "%.0f MB", $1/1e6}'))"
}
case "$what" in
  android) android ;; server) server ;; docker) docker_img ;;
  all) android; server; docker_img ;;
esac
