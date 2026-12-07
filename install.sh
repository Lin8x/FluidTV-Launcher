#!/bin/sh
# Installs the FluidTV server on Linux or macOS, checked against the signed release.
#
#   curl -fsSL https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/install.sh | sh -s -- --server
#   sh install.sh --server              install (or update) and start it as a service, port 8686
#   sh install.sh --server --uninstall  stop and remove the service and the program (your data stays)
#
# It downloads FluidTV-Server-<system>-<cpu>.tar.gz and SHA256SUMS from the newest release, checks
# SHA256SUMS against the FluidTV release key with gpg when gpg is installed, checks the download
# against SHA256SUMS, puts fluidtv-server in /usr/local/bin and runs "fluidtv-server install".
# The FluidTV app itself goes on your TV: see docs/installation.md.
set -eu
REPO="Lin8x/FluidTV-Launcher"
BASE="https://github.com/$REPO/releases/latest/download"
FPR="4C91C21A61E0B3EA1EF922299374D3E31E707A2F"
server=0; uninstall=0
for a in "$@"; do
  case "$a" in
    --server) server=1 ;;
    --uninstall) uninstall=1 ;;
    -h|--help) sed -n '2,13p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "Unknown option $a (see --help)" >&2; exit 2 ;;
  esac
done
if [ "$server" != 1 ]; then
  echo "This installs the FluidTV server: run it with --server."
  echo "The FluidTV app goes on your TV: https://github.com/$REPO#android"
  exit 2
fi
sudo=""; [ "$(id -u)" = 0 ] || sudo="sudo"
case "$(uname -s)" in Linux) os=Linux ;; Darwin) os=macOS; sudo="" ;; *) echo "Use Docker or the Windows .zip on this system." >&2; exit 1 ;; esac
case "$(uname -m)" in x86_64|amd64) arch=amd64 ;; aarch64|arm64) arch=arm64 ;; *) echo "No build for $(uname -m); use Docker." >&2; exit 1 ;; esac
bin=/usr/local/bin/fluidtv-server
[ "$os" = macOS ] && { bin="$HOME/.local/bin/fluidtv-server"; mkdir -p "$HOME/.local/bin"; }

if [ "$uninstall" = 1 ]; then
  if [ -x "$bin" ]; then $sudo "$bin" uninstall || true; $sudo rm -f "$bin"; fi
  echo "✓ FluidTV server removed. Your data is still there (Linux: /var/lib/fluidtv)."
  exit 0
fi

tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
asset="FluidTV-Server-$os-$arch.tar.gz"
echo "› Downloading $asset"
curl -fsSL -o "$tmp/$asset" "$BASE/$asset"
curl -fsSL -o "$tmp/SHA256SUMS" "$BASE/SHA256SUMS"
if command -v gpg >/dev/null 2>&1; then
  curl -fsSL -o "$tmp/SHA256SUMS.asc" "$BASE/SHA256SUMS.asc"
  curl -fsSL -o "$tmp/key.asc" "https://raw.githubusercontent.com/$REPO/main/docs/release-key.asc"
  export GNUPGHOME="$tmp/gnupg"; mkdir -m 700 "$GNUPGHOME"
  gpg --batch --quiet --import "$tmp/key.asc" 2>/dev/null
  gpg --batch --status-fd 1 --verify "$tmp/SHA256SUMS.asc" "$tmp/SHA256SUMS" 2>/dev/null | grep -q "VALIDSIG $FPR" \
    || { echo "✗ SHA256SUMS is not signed by the FluidTV release key." >&2; exit 1; }
  echo "✓ SHA256SUMS is signed by the FluidTV release key"
else
  echo "• gpg isn't installed, so only the checksum is checked"
fi
want="$(grep " $asset\$" "$tmp/SHA256SUMS" | cut -d' ' -f1)"
if command -v sha256sum >/dev/null 2>&1; then got="$(sha256sum "$tmp/$asset" | cut -d' ' -f1)"; else got="$(shasum -a 256 "$tmp/$asset" | cut -d' ' -f1)"; fi
[ -n "$want" ] && [ "$want" = "$got" ] || { echo "✗ The download doesn't match SHA256SUMS." >&2; exit 1; }
echo "✓ The download matches SHA256SUMS"
tar -C "$tmp" -xzf "$tmp/$asset"
$sudo install -m 0755 "$tmp/FluidTV-Server-$os-$arch/fluidtv-server" "$bin"
echo "✓ Installed $bin ($("$bin" version))"
$sudo "$bin" install
echo
echo "Next: on the TV, Settings › Devices and linking › Link a device. Or run: ${sudo:+sudo }fluidtv-server pair${sudo:+ --data /var/lib/fluidtv}"
