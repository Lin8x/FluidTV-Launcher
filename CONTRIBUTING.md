# Contributing to FluidTV

Thanks for helping. Bug reports, ideas, testing on your TV box and pull requests are all welcome.

FluidTV is an Android TV launcher (`app/`, Kotlin and Compose for TV) with an optional Go companion
server (`server/`). The clickable mockup in `mockups/tv-launcher/` is the spec: open
`mockups/tv-launcher/index.html` in a browser to see how every screen should look and behave.

## Getting started

```bash
./scripts/setup.sh
```

```bash
./scripts/doctor.sh
```

```bash
./scripts/test.sh
```

`./scripts/dev.sh android` installs the debug build on a connected TV or the Android TV emulator
and streams its log. See [docs/building.md](docs/building.md) and
[scripts/README.md](scripts/README.md).

Before opening a pull request, run `./scripts/check.sh` (everything CI checks).

## Commits

- Use [Conventional Commits](https://www.conventionalcommits.org/): `feat:`, `fix:`, `docs:`,
  `build:`, `ci:`, `test:`, `refactor:`, `chore:`. The changelog and the next version are worked
  out from them.
- Sign your commits if you can (`git config commit.gpgsign true`); SSH and GPG signatures both work.
- Keep pull requests focused. Backup and sync formats, settings keys, server API paths and release
  file names must stay compatible, or the change must say how they migrate.

## Rules of the project

- No ads, analytics, crash-reporting services or Google Play Services, and nothing that would keep
  FluidTV out of F-Droid. New dependencies must be free software from Maven Central or Google Maven.
- No hand-written crypto: BouncyCastle and Android's own crypto only. Keep
  [docs/encryption.md](docs/encryption.md) exact.
- Everything works with a TV remote: D-pad focus, OK, Back and Menu. Test on a low-RAM box or the
  emulator with 2 GB.
- Use made-up names, apps and data in code, tests and screenshots. Never commit keys, server codes,
  recovery words or real backups.

## Testing on your TV

Try new releases and [open an issue](https://github.com/Lin8x/FluidTV-Launcher/issues/new/choose)
with your box, its Android version and what works or doesn't. The Home button, Orbot and the backup
places most need testing on real hardware.

## Code of conduct and security

Please follow the [code of conduct](CODE_OF_CONDUCT.md). Report security problems privately, as
[SECURITY.md](SECURITY.md) describes.

## License

By contributing you agree that your contributions are licensed under the Apache License 2.0.
