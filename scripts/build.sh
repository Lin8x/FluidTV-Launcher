#!/usr/bin/env bash
# Builds FluidTV into dist/ with the stable release file names.
#
#   ./scripts/build.sh [android|docker|server|all]   (default: android)
#   ./scripts/build.sh android --release              signed release APKs (needs the signing env:
#                                                     ANDROID_KEYSTORE_B64, ANDROID_KEYSTORE_PASSWORD,
#                                                     ANDROID_KEY_ALIAS); unsigned without it
#
#   android  APKs per ABI and universal: dist/FluidTV-<abi>.apk
#   server   static server binaries: dist/FluidTV-Server-* (Linux .tar.gz/.deb/.rpm, macOS .tar.gz, Windows .zip)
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
  step "Server $v: Linux, macOS and Windows"
  local d="dist/server-build"; rm -rf "$d"; mkdir -p "$d"
  for t in linux/amd64 linux/arm64 darwin/amd64 darwin/arm64 windows/amd64; do
    local os="${t%/*}" arch="${t#*/}" exe=fluidtv-server
    [[ "$os" == windows ]] && exe=fluidtv-server.exe
    go_run sh -c "CGO_ENABLED=0 GOOS=$os GOARCH=$arch go build -trimpath -ldflags='-s -w -X main.version=$v' -o ./.out/$os-$arch/$exe ."
    local pkg osn; osn="$(case $os in linux) echo Linux ;; darwin) echo macOS ;; windows) echo Windows ;; esac)"
    local stage="$d/FluidTV-Server-$osn-$arch"; mkdir -p "$stage"
    mv "server/.out/$os-$arch/$exe" "$stage/"
    cp LICENSE NOTICE "$stage/" 2>/dev/null || true
    printf 'FluidTV server %s. Port 8686.\n\nRun it:      ./%s\nAs a service: %s install\nSee it:      ./%s status\nDocs: https://github.com/%s/blob/main/docs/self-hosting.md\n' "$v" "$exe" "$( [[ $os == linux ]] && echo "sudo ./$exe" || echo "./$exe" )" "$exe" "$REPO" >"$stage/README.txt"
    if [[ "$os" == windows ]]; then pkg="dist/FluidTV-Server-$osn-$arch.zip"; (cd "$d" && rm -f "../${pkg#dist/}" && zip -qr "../${pkg#dist/}" "FluidTV-Server-$osn-$arch")
    else pkg="dist/FluidTV-Server-$osn-$arch.tar.gz"; tar -C "$d" -czf "$pkg" "FluidTV-Server-$osn-$arch"; fi
  done
  rm -rf server/.out
  # .deb and .rpm for Linux, with the hardened systemd unit (nfpm, run in its container).
  if have docker; then
    for arch in amd64 arm64; do
      cp "$d/FluidTV-Server-Linux-$arch/fluidtv-server" server/packaging/fluidtv-server
      for fmt in deb rpm; do
        docker run --rm -u "$(id -u):$(id -g)" -e VERSION="$v" -e ARCH="$arch" -v "$ROOT:/src" -w /src/server/packaging goreleaser/nfpm:latest \
          package --config nfpm.yaml --packager "$fmt" --target "/src/dist/" >/dev/null
      done
      rm -f server/packaging/fluidtv-server
    done
    for f in dist/fluidtv-server_*_amd64.deb dist/fluidtv-server_*_arm64.deb dist/fluidtv-server-*.x86_64.rpm dist/fluidtv-server-*.aarch64.rpm; do
      [[ -f "$f" ]] || continue
      case "$f" in *amd64.deb) mv "$f" dist/FluidTV-Server-Linux-amd64.deb ;; *arm64.deb) mv "$f" dist/FluidTV-Server-Linux-arm64.deb ;;
        *x86_64.rpm) mv "$f" dist/FluidTV-Server-Linux-amd64.rpm ;; *aarch64.rpm) mv "$f" dist/FluidTV-Server-Linux-arm64.rpm ;; esac
    done
  else warn "No Docker: skipping the .deb and .rpm"; fi
  rm -rf "$d"
  ok "dist/FluidTV-Server-*: Linux (.tar.gz, .deb, .rpm), macOS (.tar.gz), Windows (.zip)"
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
