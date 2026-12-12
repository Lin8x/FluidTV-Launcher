# Building from source

FluidTV is one Android app module (`app/`, Kotlin, Jetpack Compose and Compose for TV) and a Go
server (`server/`). Everything runs through `./scripts/`; see
[scripts/README.md](../scripts/README.md) for every option.

## What you need

- Linux or macOS (Windows through WSL2).
- JDK 17 or newer.
- The Android SDK with platform `android-37.2` and build-tools 36. `./scripts/setup.sh` installs
  them into `~/Android/Sdk` without sudo.
- For the server: Go 1.27, or Docker (the scripts fall back to a Go container).

```bash
./scripts/setup.sh
```

```bash
./scripts/doctor.sh
```

`doctor.sh` checks every tool and says how to fix anything missing.

## The app

```bash
./scripts/build.sh android
```

Debug APKs land in `dist/` as `FluidTV-arm64-v8a.apk`, `FluidTV-armeabi-v7a.apk`,
`FluidTV-x86_64.apk` and `FluidTV-universal.apk`. The debug build has the app ID
`io.github.lin8x.fluidtv.debug`, so it installs next to a release build.

To install it on a connected TV and stream its log:

```bash
./scripts/dev.sh android
```

A release build (`./scripts/build.sh android --release`) is minified with R8. It is signed only if
`ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD` and `ANDROID_KEY_ALIAS` are set; otherwise the
APKs are unsigned and the script says so. Sign them with your own key to install them.

Plain Gradle works too: `./gradlew assembleDebug`, with the APKs in
`app/build/outputs/apk/debug/`.

## Try it in the emulator

`./scripts/emulator.sh` makes an Android TV emulator set up like an onn 4K box (Google TV 14, 2 GB,
1920×1080, a keyboard that works like a remote), starts it, builds FluidTV and installs it:

```bash
./scripts/emulator.sh
```

| Option | What it does |
| --- | --- |
| `--fresh` | Clears FluidTV's data, so the first-run setup starts again |
| `--wipe` | Starts the emulator factory-reset |
| `--restricted` | Puts Android's "restricted setting" block on FluidTV, like a USB install, to try the Accessibility fix |
| `--release` | Installs a release build (minified, signed with your debug key) instead of debug |
| `--api 36` | Google TV 16 instead of 14 |
| `--ram 1024` | A 1 GB box (Lite mode turns on by itself) |
| `--headless` | No window |
| `--stop` | Shuts it down |

Keys: arrows, Enter = OK, Esc = Back, Home. It needs hardware virtualization (KVM on Linux); the
first run downloads the system image (about 1 GB). Debug builds also have a test hook for things an
emulator can't do, like holding Home for 5 seconds:

```bash
adb shell am broadcast -p io.github.lin8x.fluidtv.debug -a io.github.lin8x.fluidtv.TEST_KEY --ei code 3 --ei hold 6000
```

`./scripts/ui-test.sh` drives Settings with the D-pad on the running emulator (or a TV) and checks
every Down and Up moves exactly one row. `./scripts/adb-perf.sh -` measures how smooth the home screen
is (`--headless` emulators render with a software GPU, so compare numbers from the same setup).

To set FluidTV up on a real TV from your computer (restricted settings, Accessibility, hidden
permissions, optionally the ADB home), use `./scripts/adb-setup.sh` (it finds the TV by itself; [docs/adb.md](adb.md)).

## The server

The server also builds for Linux as static binaries (amd64 and arm64):

```bash
./scripts/build.sh server
```

The Docker image (`fluidtv-server:<version>`):

```bash
./scripts/build.sh docker
```

Run it with reload while you work on it:

```bash
./scripts/dev.sh server
```

## Tests and checks

```bash
./scripts/test.sh
```

That runs the JVM unit tests (crypto test vectors, tampering, old backups, sync conflicts, update
and backup rules), the server's Go tests, the scripts, and a smoke test of every APK and the server
image. `./scripts/check.sh` runs lint and every test, the same as CI.

## Versions and releases

The version lives in `VERSION`. Gradle derives `versionCode` from it and the server gets it at build
time. Releases are made by the maintainer with `./scripts/release.sh`, and signed in GitHub Actions
with keys that never leave GitHub's secrets; see [scripts/README.md](../scripts/README.md).

## Project layout

```
app/src/main/java/io/github/lin8x/fluidtv/
  data/      settings as JSON trees, defaults and presets, encrypted store, apps, icon packs, crypto
  ui/        controller, theme, focus system, home modes, tiles, widgets, settings, onboarding, screens
  feature/   live data, Tor (Orbot), VPN, backups and places, sync, phone remote, files, capture, updates
  service/   Accessibility (Home button), notification listener, screen recording
app/src/test/ JVM unit tests
server/      Go companion server, Dockerfile, compose.yaml, packaging
design/      the HTML mockup the app is built from
scripts/     dev and release scripts
docs/        documentation and artwork
```

Settings use the mockup's dotted keys (`e.shadow`, `pb.style`, `D.lockOn`), so presets, per-row
resets and sync changes all work on the same paths.
