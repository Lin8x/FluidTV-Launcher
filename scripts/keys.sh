#!/usr/bin/env bash
# Makes FluidTV's release signing keys, once. Run it yourself, in your own terminal:
#
#   ./scripts/keys.sh             make the keys (once)
#   ./scripts/keys.sh --publish   finish steps 3-4 from the newest backup, if an earlier run
#                                 stored the secrets but stopped before publishing the public key
#
# It makes, in a private temporary folder (in memory where possible):
#   - the OpenPGP release key "FluidTV Launcher Releases <<the address you type>>" (Ed25519,
#     signing only, expires in 3 years) and its revocation certificate;
#   - the Android release keystore (RSA 4096, alias "fluidtv", valid 30 years).
# Then it:
#   1. writes an encrypted backup of all of it (keys, revocation certificate, keystore and their
#      generated passwords) to ~/Lin8x-signing-backup/fluidtv/. GnuPG asks YOU for the
#      backup passphrase (twice, then once more to check the backup opens). The script never
#      chooses, shows, prints or logs it. Keep it somewhere safe and offline: without it the
#      backup can't be opened;
#   2. stores the signing material as GitHub Actions secrets with `gh secret set` (values go
#      through stdin, never the command line): RELEASE_GPG_PRIVATE_KEY, RELEASE_GPG_PASSPHRASE,
#      ANDROID_KEYSTORE_B64, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS;
#   3. writes the public key to docs/release-key.asc and its fingerprint to
#      docs/release-key.fingerprint, commits them (signed) on main and pushes;
#   4. uploads the public key to keys.openpgp.org and asks it to email <the address you type> a
#      link that makes the key findable by that address (click it);
#   5. deletes the temporary folder.
# The keys' own passwords are random and never shown; they're in the backup and the secrets.
#
# Needs: gpg (2.2+), gh signed in with access to the repository's secrets, keytool (a JDK),
# curl and jq. It stops before making anything if a key already exists or something is missing.
set -euo pipefail
set +x
umask 077
cd "$(dirname "$0")/.."

REPO="Lin8x/FluidTV-Launcher"
UID_NAME="FluidTV Launcher Releases"
DEFAULT_EMAIL="lin8x.github@gmail.com"
UID_EMAIL="${FLUIDTV_RELEASE_EMAIL:-}"
ALIAS="fluidtv"
BACKUP_DIR="$HOME/Lin8x-signing-backup/fluidtv"

say() { printf '\033[1m›\033[0m %s\n' "$*"; }
ok() { printf '\033[32m✓\033[0m %s\n' "$*"; }
die() { printf '\033[31m✗\033[0m %s\n' "$*" >&2; exit 1; }
[[ "${1:-}" =~ ^(-h|--help)$ ]] && { sed -n '2,32p' "$0" | sed 's/^# \{0,1\}//'; exit 0; }
MODE="make"
case "${1:-}" in "") ;; --publish) MODE=publish ;; *) die "Unknown option $1 (see --help)." ;; esac
[[ $# -le 1 ]] || die "keys.sh takes at most one option (see --help)."
have_passphrase || [[ -t 0 && -t 1 ]] || die "Run this in your own terminal (GnuPG asks for the backup passphrase), or put it in $PASS_FILE."
# With the passphrase file (or LIN8X_SIGNING_PASSPHRASE) GnuPG reads it on fd 3; otherwise it asks you.
if have_passphrase; then gpgpass=(--batch --pinentry-mode loopback --passphrase-fd 3); else gpgpass=(); fi
gpgp() { if (( ${#gpgpass[@]} )); then with_passphrase gpg "${gpgpass[@]}" "$@"; else gpg "$@"; fi; }

if [[ "$MODE" == make && -z "$UID_EMAIL" ]]; then
  read -r -p "Email for the release key (public, shown on keys.openpgp.org) [$DEFAULT_EMAIL]: " UID_EMAIL
  UID_EMAIL="${UID_EMAIL:-$DEFAULT_EMAIL}"
fi
[[ "$MODE" == publish || "$UID_EMAIL" == *@*.* ]] || die "That doesn't look like an email address."
say "Checking before making anything"
for c in gpg gh keytool curl jq git base64; do command -v "$c" >/dev/null || die "Missing $c."; done
gh auth status >/dev/null 2>&1 || die "Sign in to GitHub first: gh auth login"
gh secret list --repo "$REPO" >/dev/null 2>&1 || die "gh can't read $REPO's secrets (needs admin access)."
have_secret=0
grep -qx RELEASE_GPG_PRIVATE_KEY <<<"$(gh secret list --repo "$REPO" --json name --jq '.[].name')" && have_secret=1
if [[ "$MODE" == make && $have_secret == 1 ]]; then
  die "The repository already has a release key secret. If the last run stopped before publishing, run: ./scripts/keys.sh --publish"
fi
[[ "$MODE" == make || $have_secret == 1 ]] || die "No release key secret in $REPO yet: run ./scripts/keys.sh first."

[[ ! -e docs/release-key.asc && ! -e docs/release-key.fingerprint ]] || die "docs/release-key.* already exist: the release key was made before."
[[ "$(git rev-parse --abbrev-ref HEAD)" == main ]] || die "Switch to main first."
[[ -z "$(git status --porcelain)" ]] || die "Commit or stash your changes first (this script commits the public key)."
git pull --ff-only --quiet origin main || die "Couldn't update main from GitHub."
[[ -n "$(git config user.signingkey)" ]] || die "Set up commit signing first (git config user.signingkey)."
ok "Ready"

# A private working folder, in memory where possible, removed however the script ends.
base="${XDG_RUNTIME_DIR:-}"
[[ -d "$base" && -w "$base" ]] || base="$(dirname "$(mktemp -u)")"
WORK="$(mktemp -d "$base/fluidtv-keys.XXXXXXXX")"
cleanup() {
  gpgconf --homedir "$WORK/gnupg" --kill all >/dev/null 2>&1 || true
  if command -v shred >/dev/null; then find "$WORK" -type f -exec shred -u {} + 2>/dev/null || true; fi
  rm -rf "$WORK"
}
trap cleanup EXIT INT TERM
export GNUPGHOME="$WORK/gnupg"
GPG_TTY="$(tty)"
export GPG_TTY
mkdir -m 700 "$GNUPGHOME"
mkdir -m 700 "$WORK/out"

publish_from_backup() {
  local readme backup
  readme="$(find "$BACKUP_DIR" -maxdepth 1 -name 'README-*.txt' -printf '%T@ %p\n' 2>/dev/null | sort -rn | head -n1 | cut -d' ' -f2-)"
  [[ -n "$readme" ]] || die "No finished backup in $BACKUP_DIR."
  FPR="$(awk '/fingerprint/ {print $2; exit}' "$readme")"
  [[ "$FPR" =~ ^[0-9A-F]{40}$ ]] || die "Couldn't read the fingerprint from $readme."
  backup="$BACKUP_DIR/fluidtv-signing-${readme#"$BACKUP_DIR"/README-}"
  backup="${backup%.txt}.tar.gpg"
  [[ -f "$backup" ]] || die "$backup is missing."
  say "Opening $(basename "$backup"): GnuPG asks for the backup passphrase"
  gpgp --quiet --no-symkey-cache --decrypt "$backup" | tar -C "$WORK/out" -xf - ||
    die "The backup didn't open with that passphrase."
  gpg --batch --quiet --import "$WORK/out/release-key.asc" 2>/dev/null
  gpg --batch --with-colons --list-keys "$FPR" >/dev/null 2>&1 || die "The backup's key doesn't match $FPR."
  UID_EMAIL="$(gpg --batch --with-colons --list-keys "$FPR" | awk -F: '/^uid:/ {print $10; exit}' | sed 's/.*<\(.*\)>.*/\1/')"
  APK_CERT="$(keytool -list -v -keystore "$WORK/out/android-release.p12" -alias "$ALIAS" \
    -storepass:file "$WORK/out/android-keystore-password.txt" 2>/dev/null | awk '/SHA256:/ {print $2; exit}')"
  [[ -n "$APK_CERT" ]] || die "Couldn't read the keystore's certificate."
  ok "Release key $FPR; Android certificate $APK_CERT"
}

make_keys() {
# Random passwords for the keys themselves (never displayed).
gen_secret() { head -c 32 /dev/urandom | base64 | tr -d '/+=\n' | head -c 40; }
gen_secret >"$WORK/out/gpg-passphrase.txt"
gen_secret >"$WORK/out/android-keystore-password.txt"

say "Making the OpenPGP release key"
gpg --batch --quiet --pinentry-mode loopback --passphrase-file "$WORK/out/gpg-passphrase.txt" \
  --quick-gen-key "$UID_NAME <$UID_EMAIL>" ed25519 sign 3y
FPR="$(gpg --batch --with-colons --list-secret-keys "$UID_EMAIL" | awk -F: '/^fpr:/ {print $10; exit}')"
[[ "$FPR" =~ ^[0-9A-F]{40}$ ]] || die "Couldn't read the new key's fingerprint."
gpg --batch --armor --export "$FPR" >"$WORK/out/release-key.asc"
gpg --batch --pinentry-mode loopback --passphrase-file "$WORK/out/gpg-passphrase.txt" \
  --armor --export-secret-keys "$FPR" >"$WORK/out/release-key-SECRET.asc"
cp "$GNUPGHOME/openpgp-revocs.d/$FPR.rev" "$WORK/out/release-key-revocation.rev"
ok "Release key $FPR"

say "Making the Android release keystore"
keytool -genkeypair -noprompt -storetype PKCS12 -keystore "$WORK/out/android-release.p12" \
  -alias "$ALIAS" -keyalg RSA -keysize 4096 -validity 10950 \
  -dname "CN=Lin8x, O=FluidTV, C=US" \
  -storepass:file "$WORK/out/android-keystore-password.txt" >/dev/null 2>&1 ||
  die "keytool couldn't make the keystore."
APK_CERT="$(keytool -list -v -keystore "$WORK/out/android-release.p12" -alias "$ALIAS" \
  -storepass:file "$WORK/out/android-keystore-password.txt" 2>/dev/null | awk '/SHA256:/ {print $2; exit}')"
[[ -n "$APK_CERT" ]] || die "Couldn't read the keystore's certificate."
ok "Android keystore (certificate SHA-256 $APK_CERT)"

cat >"$WORK/out/README.txt" <<EOF
FluidTV signing keys, made $(date -u +%F) by scripts/keys.sh.

OpenPGP release key: $UID_NAME <$UID_EMAIL>
  fingerprint  $FPR
  secret key   release-key-SECRET.asc   (its passphrase: gpg-passphrase.txt)
  revocation   release-key-revocation.rev  (gpg --import it to revoke the key if it's lost or leaked)
Android release keystore: android-release.p12, alias $ALIAS
  certificate SHA-256  $APK_CERT
  password     android-keystore-password.txt (store and key)

These are also GitHub Actions secrets in $REPO: RELEASE_GPG_PRIVATE_KEY, RELEASE_GPG_PASSPHRASE,
ANDROID_KEYSTORE_B64, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS.
EOF

say "Encrypting the backup: GnuPG asks for a backup passphrase you choose (twice)"
mkdir -p "$BACKUP_DIR"
chmod 700 "$BACKUP_DIR"
backup="$BACKUP_DIR/fluidtv-signing-$(date -u +%Y%m%d)-${FPR: -16}.tar.gpg"
[[ ! -e "$backup" ]] || die "$backup already exists."
# Symmetric AES-256 with the strongest S2K GnuPG offers. The passphrase prompt comes from GnuPG's
# own pinentry, in your terminal or a dialog; this script never sees it.
tar -C "$WORK/out" -cf - . | gpgp --symmetric --cipher-algo AES256 --s2k-mode 3 --s2k-digest-algo SHA512 \
  --s2k-count 65011712 --no-symkey-cache --output "$backup"
chmod 600 "$backup"
say "Checking the backup opens: GnuPG asks for the backup passphrase once more"
gpgp --quiet --no-symkey-cache --decrypt "$backup" 2>/dev/null | tar -tf - >/dev/null ||
  die "The backup didn't open with that passphrase. Nothing was published; run keys.sh again."
cp "$WORK/out/README.txt" "$BACKUP_DIR/README-$(date -u +%Y%m%d)-${FPR: -16}.txt"
ok "Backup in $backup"

say "Storing the GitHub Actions secrets"
put() { gh secret set "$1" --repo "$REPO" <"$2" >/dev/null || die "Couldn't set the secret $1."; }
put RELEASE_GPG_PRIVATE_KEY "$WORK/out/release-key-SECRET.asc"
put RELEASE_GPG_PASSPHRASE "$WORK/out/gpg-passphrase.txt"
base64 <"$WORK/out/android-release.p12" | tr -d '\n' >"$WORK/out/android-release.p12.b64"
put ANDROID_KEYSTORE_B64 "$WORK/out/android-release.p12.b64"
put ANDROID_KEYSTORE_PASSWORD "$WORK/out/android-keystore-password.txt"
printf '%s' "$ALIAS" >"$WORK/out/alias.txt"
put ANDROID_KEY_ALIAS "$WORK/out/alias.txt"
ok "Secrets stored"

}

if [[ "$MODE" == make ]]; then make_keys; else publish_from_backup; fi

say "Publishing the public key in the repository"
mkdir -p docs
cp "$WORK/out/release-key.asc" docs/release-key.asc
printf '%s\n' "$FPR" >docs/release-key.fingerprint
printf '%s\n' "$APK_CERT" >docs/android-signing-certificate.sha256
chmod 644 docs/release-key.asc docs/release-key.fingerprint docs/android-signing-certificate.sha256
git add docs/release-key.asc docs/release-key.fingerprint docs/android-signing-certificate.sha256
git commit -S --quiet -m "docs(release): publish the release signing key

OpenPGP $FPR ($UID_NAME <$UID_EMAIL>), Ed25519, expires in 3 years.
Android signing certificate SHA-256 $APK_CERT."
git push --quiet origin main || die "Couldn't push; push main yourself (the key files are committed)."
ok "docs/release-key.asc committed and pushed"

say "Uploading the public key to keys.openpgp.org"
token="$(jq -n --rawfile k docs/release-key.asc '{keytext: $k}' |
  curl -fsS -H 'Content-Type: application/json' --data @- https://keys.openpgp.org/vks/v1/upload | jq -r .token)" || token=""
if [[ -n "$token" && "$token" != null ]]; then
  jq -n --arg t "$token" --arg a "$UID_EMAIL" '{token: $t, addresses: [$a]}' |
    curl -fsS -H 'Content-Type: application/json' --data @- https://keys.openpgp.org/vks/v1/request-verify >/dev/null &&
    ok "Uploaded; keys.openpgp.org emailed $UID_EMAIL a link to confirm the address" ||
    printf '  Uploaded, but asking for the confirmation email failed; do it at https://keys.openpgp.org/upload\n'
else
  printf '  Upload failed; upload docs/release-key.asc at https://keys.openpgp.org/upload\n'
fi

echo
ok "Done. Release key $FPR; Android certificate $APK_CERT."
echo "  Keep the backup passphrase safe. The next release (./scripts/release.sh) signs with these keys."
