# Verifying downloads

Every release is built and signed by GitHub Actions. You can check that a file is the official one,
unchanged.

## Fingerprints

| What | Fingerprint |
| --- | --- |
| OpenPGP release key, "FluidTV Launcher Releases" ([docs/release-key.asc](release-key.asc)) | `4C91 C21A 61E0 B3EA 1EF9  2229 9374 D3E3 1E70 7A2F` |
| Android APK signing certificate, SHA-256 | `DC:51:93:32:BC:E5:8D:D9:15:BB:67:46:2D:B6:67:1E:46:E8:3A:57:F6:D4:35:3F:77:9D:A0:2D:E6:FC:37:16` |
| Server image | Signed with Sigstore cosign (keyless) by `.github/workflows/release.yml` on a `v*` tag |

The same values are in [release-key.fingerprint](release-key.fingerprint) and
[android-signing-certificate.sha256](android-signing-certificate.sha256), and the key is on
[keys.openpgp.org](https://keys.openpgp.org/search?q=4C91C21A61E0B3EA1EF922299374D3E31E707A2F).

## The easy way

From a clone of this repository:

```bash
./scripts/verify.sh FluidTV-arm64-v8a.apk
```

```bash
./scripts/verify.sh FluidTV-arm64-v8a.apk --version 0.2.1
```

```bash
./scripts/verify.sh --image ghcr.io/lin8x/fluidtv-launcher:0.2.1
```

Without cloning:

```bash
curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/verify.sh | bash -s -- FluidTV-arm64-v8a.apk
```

It checks that `SHA256SUMS` is signed by the release key, that your file matches its line in
`SHA256SUMS`, and, for an APK, that it is signed with the certificate above (needs `gpg`, and
`apksigner` from the Android build-tools for the APK step; `cosign` for images).

## By hand

Download `SHA256SUMS`, `SHA256SUMS.asc` and your file from the
[release](https://github.com/Lin8x/FluidTV-Launcher/releases/latest), then:

```bash
gpg --import docs/release-key.asc
```

```bash
gpg --verify SHA256SUMS.asc SHA256SUMS
```

`gpg` should say "Good signature from FluidTV Launcher Releases" with the fingerprint above.

```bash
sha256sum --check --ignore-missing SHA256SUMS
```

```bash
apksigner verify --print-certs FluidTV-arm64-v8a.apk
```

The `SHA-256 digest` it prints must match the APK certificate above.

For the image:

```bash
cosign verify ghcr.io/lin8x/fluidtv-launcher:0.2.1 --certificate-identity-regexp '^https://github.com/Lin8x/FluidTV-Launcher/.github/workflows/release.yml@refs/tags/v' --certificate-oidc-issuer https://token.actions.githubusercontent.com
```

## On the TV

FluidTV's own updater checks every downloaded APK against `SHA256SUMS` before handing it to
Android, and Android refuses an update that isn't signed with the same certificate as the
installed app. See [updating.md](updating.md).
