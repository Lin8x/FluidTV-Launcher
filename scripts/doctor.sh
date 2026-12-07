#!/usr/bin/env bash
# Checks everything FluidTV's scripts need and says how to fix what's missing. Changes nothing.
#
#   ./scripts/doctor.sh
. "$(dirname "$0")/_lib.sh"
[[ "${1:-}" =~ ^(-h|--help)$ ]] && { usage; exit 0; }
bad=0; soft=0
need() { if eval "$2" >/dev/null 2>&1; then ok "$1"; else warn "$1: $3"; bad=$((bad + 1)); fi; }
nice() { if eval "$2" >/dev/null 2>&1; then ok "$1"; else warn "$1: $3"; soft=$((soft + 1)); fi; }

step "Build tools"
jv="$(java -version 2>&1 | awk -F'"' '/version/ {print $2}' | cut -d. -f1 || echo 0)"
need "Java $jv (17 or newer)" "[[ ${jv:-0} -ge 17 ]]" "run ./scripts/setup.sh"
sdk="$(sdk_dir)"
need "Android SDK at $sdk" "[[ -d '$sdk/platforms' ]]" "run ./scripts/setup.sh"
need "Android platform 37.2 (Compose needs compileSdk 37.1+)" "[[ -d '$sdk/platforms/android-37.2' ]]" "$sdk/cmdline-tools/latest/bin/sdkmanager 'platforms;android-37.2'"
need "build-tools (apksigner, aapt2)" "[[ -x '$(build_tool apksigner)' ]]" "sdkmanager 'build-tools;36.0.0'"
need "Gradle wrapper" "[[ -x gradlew ]]" "it should be in the repository; git checkout gradlew"
need "local.properties" "[[ -f local.properties ]]" "run ./scripts/setup.sh (or set ANDROID_HOME)"
nice "adb" "[[ -x '$(adb_bin)' ]]" "sdkmanager platform-tools (needed by dev.sh)"
need "Docker (server build, Go tests)" "docker info" "install and start Docker; see ./scripts/setup.sh"
nice "Go (optional; Docker is used otherwise)" "have go" "not needed"

step "Ports"
for p in 8686 8687; do
  nice "port $p free" "! (exec 3<>/dev/tcp/127.0.0.1/$p) 2>/dev/null" "something is listening on $p (server 8686, phone remote 8687 on the TV)"
done

step "Release tooling"
nice "jq" "have jq" "install jq (status.sh, release.sh)"
nice "gh signed in" "gh auth status" "gh auth login"
nice "git-cliff" "have git-cliff" "cargo install git-cliff (changelog)"
nice "gpg" "have gpg" "install GnuPG (verify.sh)"
nice "cosign" "have cosign" "https://docs.sigstore.dev/cosign/system_config/installation/ (verify.sh --image)"
nice "shellcheck" "have shellcheck || docker image inspect koalaman/shellcheck:stable" "lint.sh pulls it with Docker when missing"
nice "git commit signing" "[[ -n \"\$(git config user.signingkey)\" ]]" "git config user.signingkey <key>; release tags are signed"

step "Signing (read from GitHub secrets in CI, or from the environment)"
secrets=""
if have gh && gh auth status >/dev/null 2>&1; then secrets="$(gh secret list --repo "$REPO" --json name --jq '.[].name' 2>/dev/null || true)"; fi
missing=()
for s in ANDROID_KEYSTORE_B64 ANDROID_KEYSTORE_PASSWORD ANDROID_KEY_ALIAS RELEASE_GPG_PRIVATE_KEY RELEASE_GPG_PASSPHRASE; do
  if [[ -n "${!s:-}" ]] || grep -qx "$s" <<<"$secrets"; then ok "$s"; else missing+=("$s"); fi
done
# The backup passphrase file: checked, never read.
pf="${LIN8X_SIGNING_PASSPHRASE_FILE:-$HOME/.config/lin8x/signing-passphrase}"
if [[ -n "${LIN8X_SIGNING_PASSPHRASE:-}" ]]; then ok "signing passphrase (LIN8X_SIGNING_PASSPHRASE)"
elif [[ -f "$pf" ]]; then
  m="$(stat -c %a "$pf" 2>/dev/null || stat -f %Lp "$pf")"
  [[ "$m" == 600 || "$m" == 400 ]] && ok "signing passphrase file ($pf)" || warn "$pf is readable by others (mode $m): chmod 600 \"$pf\""
else warn "No signing passphrase file ($pf). keys.sh will ask for it instead."; fi
[[ -s docs/release-key.asc && -s docs/release-key.fingerprint ]] && ok "public release key published (docs/release-key.asc)" || missing+=("docs/release-key.asc")
if (( ${#missing[@]} )); then
  warn "Not set up yet: ${missing[*]}"
  echo "    Release signing keys don't exist yet. When you're ready, run ./scripts/keys.sh yourself, in"
  echo "    your own terminal: it makes them, asks YOU for the backup passphrase, and stores the secrets."
  echo "    Debug builds, tests and --dry-run releases work without them."
fi

echo
if (( bad )); then die "$bad required item(s) missing, $soft optional."; fi
ok "Ready to build and test ($soft optional item(s) missing)."
