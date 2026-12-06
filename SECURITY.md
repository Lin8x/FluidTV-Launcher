# Security

## Reporting a vulnerability

Please report security problems privately through
[GitHub's private vulnerability reporting](https://github.com/Lin8x/FluidTV-Launcher/security/advisories/new),
not in a public issue. Include what you found, how to reproduce it, and the version.

You'll get an answer within a week. Fixes go into a new release as soon as possible, with credit
if you'd like it.

## Supported versions

Nothing has been released yet; the first release will be 0.2.0. After that, only the latest
release gets security fixes.

## What FluidTV does to stay safe

- No ads, no analytics, no Google Play Services. FluidTV makes no network call to Google unless
  you add Google Drive as a backup place.
- Backups and sync can be encrypted. Settings › Encryption picks Off, Standard or Strong:
  - Standard: AES-256-GCM with a key derived from your PIN.
  - Strong: AES-256-GCM-SIV, Argon2id tuned to about one second on your TV, and hybrid
    X25519 + ML-KEM-768 keys for pairing and sync.
  The device key is kept in Android's Keystore, in StrongBox where the TV has one. Every file
  carries a version header, so older backups still restore. The cryptography comes from
  BouncyCastle; FluidTV itself has not been independently audited.
- Tor is provided by Orbot, not built in. When "Use Tor" is on and Orbot isn't running,
  updates fail instead of going out without Tor.
- Updates are checked against the release's `SHA256SUMS`, and Android refuses any APK not
  signed with the same key as the installed app.
- The server image runs as a non-root user in a distroless image with no shell.
- Releases are built only by GitHub Actions. Container images are signed with Sigstore cosign
  (keyless). The OpenPGP release key for `SHA256SUMS` ("FluidTV Launcher Releases") doesn't
  exist yet; its fingerprint will be published in `docs/release-key.fingerprint` and the README
  before the first release.
- Dependencies are kept up to date by Dependabot.
