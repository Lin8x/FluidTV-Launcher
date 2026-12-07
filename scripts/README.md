# Dev scripts

Plain bash scripts for building, testing and releasing. Run them from anywhere; each prints its
usage with `--help`. Commits follow [Conventional Commits](https://www.conventionalcommits.org/)
(`feat:`, `fix:`, `docs:`, `build:`, `ci:`, `test:`, `chore:`), which is how the changelog and the
next version are worked out.

| Script | What it does |
| --- | --- |
| `./scripts/setup.sh` | JDK 17+, the Android SDK in `~/Android/Sdk`, `local.properties`; checks Docker. No sudo |
| `./scripts/doctor.sh` | Checks tools, versions, ports, config and the signing setup, and says how to fix each. Changes nothing |
| `./scripts/dev.sh [android\|server]` | Install the debug build on the connected TV and stream its log, or run the server with reload |
| `./scripts/emulator.sh [--fresh\|--wipe\|--restricted\|--release\|--stop]` | An Android TV emulator set up like an onn 4K (Google TV 14, 2 GB): creates it once, starts it, installs FluidTV. See docs/building.md |
| `./scripts/adb-setup.sh <TV address> [--replace\|--undo]` | Sets FluidTV up on a TV from your computer: allows restricted settings, turns on Accessibility, grants hidden permissions; `--replace` makes Home always open FluidTV, `--undo` gives it back |
| `./scripts/mockup-status.sh [--json]` | Whether each screen mockup in `mockups/` is current, stale, superseded, a draft, or missing its link; exits 1 if an approved one is stale (CI warns). See mockups/README.md |
| `./scripts/adb-perf.sh <TV address\|->` | Measures how smooth FluidTV is on a TV over network debugging and prints a short report to send |
| `./scripts/ui-test.sh` | Remote-control checks on the emulator or a TV: in Settings, each Down and Up moves exactly one row |
| `./scripts/lint.sh` | Android lint, go vet and gofmt, bash -n and shellcheck, compose and workflow files |
| `./scripts/format.sh` | gofmt, and shfmt if installed |
| `./scripts/test.sh [all\|unit\|server\|scripts\|smoke]` | Unit and integration tests (crypto vectors, tampering, old backups, sync conflicts, updates, backups), the server API tests, the scripts, and a smoke test of every build |
| `./scripts/build.sh [android\|server\|docker\|all] [--release]` | APKs, server binaries or the server image, into `dist/` with the release file names |
| `./scripts/check.sh` | lint and every test, like CI |
| `./scripts/version.sh [x.y.z]` | Show or set the version (`VERSION`, the one source of truth) |
| `./scripts/status.sh [--no-fetch] [--json]` | This checkout, main on GitHub, the latest release and its files and signatures, what is waiting to be released. Read-only |
| `./scripts/release.sh --bump patch\|minor\|major [--beta] [--dry-run]` | Checks, bump, changelog, signed tag, push; the release workflow signs and publishes; waits for every file |
| `./scripts/verify.sh FILE \| --image REF` | Check a downloaded APK or server binary against the signed `SHA256SUMS` and the APK certificate, or an image's cosign signature |
| `./scripts/clean.sh [--all]` | Remove build output |
| `./scripts/keys.sh` | **Maintainer, once, in your own terminal.** Makes the release signing keys, asks you for the backup passphrase, stores the GitHub secrets and publishes the public key. Never run by CI or agents |
| `scripts/release-assets.sh` | The one list of files every release must have, shared by `release.sh`, `status.sh` and the release workflow |

Release signing reads keys only from GitHub secrets (in CI) or the environment:
`ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `RELEASE_GPG_PRIVATE_KEY`,
`RELEASE_GPG_PASSPHRASE`. `doctor.sh` lists the ones that are missing.
