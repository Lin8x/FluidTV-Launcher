#!/usr/bin/env bash
# Gets a fresh machine ready to build FluidTV, without sudo:
#   - a JDK 17+ (uses yours if it is new enough, otherwise Eclipse Temurin 21 into ~/.local/jdk)
#   - the Android SDK into ~/Android/Sdk (command-line tools, platform 37.2, build-tools 36,
#     platform-tools) and local.properties pointing at it
#   - checks Docker, which builds and runs the server (installing Docker needs your package
#     manager and sudo, so this prints the command instead of running it)
#
#   ./scripts/setup.sh
. "$(dirname "$0")/_lib.sh"
[[ "${1:-}" =~ ^(-h|--help)$ ]] && { usage; exit 0; }
os="$(uname -s | tr '[:upper:]' '[:lower:]')"; arch="$(uname -m)"
[[ "$os" == linux || "$os" == darwin ]] || die "setup.sh supports Linux and macOS."

step "JDK"
jv="$(java -version 2>&1 | awk -F'"' '/version/ {print $2}' | cut -d. -f1 || true)"
if [[ -n "$jv" && "$jv" -ge 17 ]]; then ok "Java $jv"
else
  dest="$HOME/.local/jdk"; mkdir -p "$dest"
  a="x64"; [[ "$arch" == aarch64 || "$arch" == arm64 ]] && a="aarch64"
  o="linux"; [[ "$os" == darwin ]] && o="mac"
  run curl -fL# "https://api.adoptium.net/v3/binary/latest/21/ga/$o/$a/jdk/hotspot/normal/eclipse" -o /tmp/jdk.tgz
  tar -xzf /tmp/jdk.tgz -C "$dest" --strip-components=1 && rm /tmp/jdk.tgz
  ok "JDK 21 in $dest. Add to your shell: export JAVA_HOME=$dest PATH=\$JAVA_HOME/bin:\$PATH"
  export JAVA_HOME="$dest" PATH="$dest/bin:$PATH"
fi

step "Android SDK"
sdk="$(sdk_dir)"; mkdir -p "$sdk"
sm="$sdk/cmdline-tools/latest/bin/sdkmanager"
if [[ ! -x "$sm" ]]; then
  o="linux"; [[ "$os" == darwin ]] && o="mac"
  url="$(curl -fsSL https://developer.android.com/studio | grep -oE "https://dl.google.com/android/repository/commandlinetools-$o-[0-9]+_latest.zip" | head -1)"
  [[ -n "$url" ]] || die "Couldn't find the Android command-line tools download."
  run curl -fL# "$url" -o /tmp/cmdline.zip
  rm -rf "$sdk/cmdline-tools/latest" /tmp/cmdline-tools && unzip -q /tmp/cmdline.zip -d /tmp && mkdir -p "$sdk/cmdline-tools" && mv /tmp/cmdline-tools "$sdk/cmdline-tools/latest" && rm /tmp/cmdline.zip
fi
yes | "$sm" --sdk_root="$sdk" --licenses >/dev/null 2>&1 || true
run "$sm" --sdk_root="$sdk" "platform-tools" "platforms;android-37.2" "build-tools;36.0.0" >/dev/null
printf 'sdk.dir=%s\n' "$sdk" >local.properties
ok "Android SDK in $sdk (local.properties written)"

step "Docker (for the server)"
if have docker && docker info >/dev/null 2>&1; then ok "Docker $(docker version --format '{{.Server.Version}}')"
elif have docker; then warn "Docker is installed but not running, or you're not in the docker group: sudo usermod -aG docker \$USER, then log in again."
else warn "Docker is missing. Install it with your package manager, e.g.: curl -fsSL https://get.docker.com | sudo sh"; fi

step "Optional tools"
for t in jq gh git-cliff cosign gpg shellcheck; do have "$t" && ok "$t" || warn "$t not found (used by status, release and verify)"; done
ok "Setup done. Next: ./scripts/doctor.sh, then ./scripts/build.sh"
