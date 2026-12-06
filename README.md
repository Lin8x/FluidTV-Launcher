# FluidTV Launcher

An ad-free, privacy-first home screen for Android TV and Google TV, made for low-RAM boxes like the onn 4K (2 GB). No ads, no analytics, no account, no Google Play Services. Apache-2.0.

App ID: `io.github.lin8x.fluidtv` · Kotlin, Jetpack Compose and Compose for TV · minSdk 26, targetSdk 37

The clickable mockup in `design/mockup/` is the spec. This app builds what it shows; where the mockup used sample data, the app uses your real apps, devices and files.

## Features

**Home screen**
- Four layouts: Fluid (big top area and rows), X (flat labelled tiles), P (icons over full-screen art with category tabs), S (one big row with round shortcuts and profile avatars).
- Your real installed apps (TV banners where apps have them), favourites, categories you can add, rename, reorder, hide and remove, and smart categories (Recently used, Recently added, Most used, Games, All apps).
- Menu key or hold OK on any tile: favourites, move, edit icon and name (style, colour, symbol, artwork, your own photo, text on the tile, icon pack), add to category, app info, auto-start, keep in background, hide, tile size, uninstall. Back within 5 seconds undoes.
- 14 presets (Shelf, Cards, Channels, Flat, Orbit, Console, Bubbles, Glass, Neon, Minimal, Retro, Paper, Duotone, Mirror) and your own saved presets.
- Tiles: shape, size, corners (rounded, squircle, pill, circle, cut, leaf, sharp), shadows, borders, gloss and sheen, colour wash, grain, reflection, inner shadow, saturation and brightness; nine focus effects; progress bars for what is playing.
- Wallpapers: ambient colour from the selected app, solid colours, gradients, a built-in landscape, your own picture; effects (stars, mesh, patterns, bokeh, aurora, snow, rain, grid) with animations; blur, dim, vignette, tint, grain.
- Widgets in the top bar, the top area or a home row: profile, Bluetooth devices with battery, clock, notifications, weather (Open-Meteo, city only), network speed, now playing, calendar (from an iCal link), system, gaming PC (Wake-on-LAN), backup status, photo frame, secure connection.
- "Just the wallpaper" (Left past the first tile), screensaver (photos, your background or its own, clock, date, weather, your text, burn-in shift), quick panel, search across apps, settings and the web, All apps, web apps, photos in rows.

**Settings**: every group, section and row from the mockup, saved per profile or per TV, with search, per-row reset (Menu) and per-section reset.

**People and privacy**
- Ten-step first-run setup and a replayable welcome tour.
- Profiles: owner, Kids (Android and web apps only), Guest (everything except apps you hide), and any you add. Profile pictures: a photo from this TV, a USB drive, your phone or Android's file picker, cropped with move and zoom, or one of 8 built-in avatars; stored encrypted on the TV and included in backups. Menu on a profile in Who's watching? edits it. Who's watching? at start, default profile.
- Lock with a PIN or password (typed twice), lock at start, after sleep or after idle time, optional erase after 10 wrong tries.
- Decoy home with its own PIN, its own apps and look, "always start in decoy", and a panic shortcut (hold Back 3 seconds).
- Settings encrypted at rest with an Android Keystore key; PINs stored only as salted PBKDF2 hashes; block screenshots of FluidTV; hide from recents; export your data; erase everything.

**System**
- Files: a file manager for `Download/FluidTV` (and USB drives) with copy, move, rename, new folder, multi-select, delete with undo, details, and opening files in the right app.
- Screenshots of any app (Accessibility, Android 11+) and screen recording (MediaProjection, H.264, the TV's own sound on Android 10+).
- Network screen (live traffic, data today and per app, devices, settings), System monitor (memory, storage, temperature, Free up memory), About with update checks.
- FluidTV Browser (WebView): bookmarks, ad and tracker blocking, reader view, private mode, text size, link-to-link focus or a D-pad pointer.
- Secure connection: Tor through [Orbot](https://orbot.app) (FluidTV starts it and routes its own traffic, FluidTV Browser and web apps through Orbot's proxy; Orbot's VPN mode covers every app; FluidTV offers to install Orbot when it's missing), or your own WireGuard tunnel (from a `.conf` file or typed in), or your VPN app. Kill switch for FluidTV's own traffic.
- Home button: the Accessibility method (no computer) and the ADB method.

**Backups, sync and phone**
- `.fluidbak` backups: the whole FluidTV state and your pictures, zstd-compressed and encrypted on the TV with a key only your TVs hold. Shown as a 32-word recovery key; optionally also unlockable with your PIN.
- Encryption for backups and sync, your choice in Settings › Encryption: **Standard** (default: AES-256-GCM, PBKDF2 for the PIN), **Strong** (AES-256-GCM-SIV with a key per file, Argon2id tuned to about a second on the box, hybrid post-quantum X25519 + ML-KEM-768 when a TV joins), or **Off** (compressed only). Every file records which one it used, so older backups always open. The master key lives in the Android Keystore, in StrongBox when the box has one.
- Backup places, as many as you like: FluidTV server, folder on the TV, USB drive, SFTP, FTP and FTPS, WebDAV, Nextcloud, SMB (Windows share), S3-compatible (Backblaze B2, Wasabi, MinIO, AWS), and Google Drive.
- Google Drive without Google Play Services: FluidTV uses Google's device sign-in (you confirm a code on your phone) and plain HTTPS calls to the Drive API, with your own OAuth client ID. No Google library is in the app, nothing contacts Google until you add a Drive place, and FluidTV can only see the files it made (`drive.file`). Every change, daily or weekly; keep the last 5, 30 or all.
- Several TVs in sync: per-TV encrypted change logs through your server (seconds) or a backup place (minutes); newest change wins (or this TV wins); each TV keeps its own network, VPN, Home method and storage; sync history with undo; add a TV with six words.
- Phone remote: scan a QR and your phone opens a page served by the TV on your home network. Remote, typing into FluidTV, sending links and files, find my remote. No app, no account.
- Share files with your PC through the server's shared folder.

## What Android TV does not allow (and what FluidTV does instead)

- **Home button on Google TV.** Google TV hides the "default home app" choice. FluidTV catches the Home button with its Accessibility service and steps in front of the stock launcher. Google TV updates have broken this before, so the dependable way is ADB (below). On plain Android TV you can pick FluidTV as the home app once.
- **Permission screens.** Some boxes hide the screens for Usage access, Notification access, All files access or Accessibility. FluidTV then shows the one-line ADB command that does the same thing.
- **Phone remote in other apps.** Android does not let an app press D-pad keys in other apps. Inside FluidTV the phone does everything; in other apps it can press Back and Home (through Accessibility). Typing from the phone goes into FluidTV's own text boxes. Mirroring phone notifications needs a phone app that does not exist yet.
- **Tor.** FluidTV uses Orbot rather than shipping its own Tor: Orbot is maintained by the Guardian Project and keeps Tor and its bridges current. FluidTV's own connections, FluidTV Browser and web apps go through Orbot's proxy; for every app on the TV turn on Orbot's VPN mode.
- **Kill switch.** FluidTV can stop its own traffic when Tor is not ready. For every app, turn on Android's "Always-on VPN" and "Block connections without VPN".
- **Stopping other apps.** A home screen may only clear cached background apps. Force-stop needs ADB.
- **Watch progress.** Android keeps other apps' "continue watching" data private, so progress bars show for whatever is playing now (from its media session).
- **Device list.** Android does not let apps list every device on your Wi-Fi; the Devices tab shows Bluetooth devices, your router, your server and your PC.
- **Calendar.** TV boxes have no calendar app, so the Calendar widget reads a private iCal (`.ics`) link you paste.
- **Sleep timer.** With Accessibility on it turns the screen off; otherwise it starts the screensaver.

### Where the app differs from the mockup on purpose

- Updates are checked against the release's `SHA256SUMS`, and Android only installs an update signed with the same key as the installed app. There is no separate GPG check.
- "Ask before a new app uses the internet", "random device address" and per-app blocking would need the VPN slot or system access; they are left out or point to Android's own settings.
- Notification mirroring from phones, clipboard sharing and "wake the TV from your phone" are not built.

## Scripts

Everything runs through `./scripts/` (see [scripts/README.md](scripts/README.md)): `setup.sh`, `doctor.sh`, `dev.sh`, `lint.sh`, `format.sh`, `test.sh`, `build.sh`, `check.sh`, `version.sh`, `status.sh`, `release.sh`, `verify.sh`, `clean.sh`, and `keys.sh` (maintainer, once). The version lives in `VERSION`; commits follow Conventional Commits; CI runs lint, tests and builds on every pull request.

## Build

Needs JDK 17 or newer and the Android SDK with platform `android-37.2` (Compose needs compileSdk 37.1 or newer) and build-tools 36.

```bash
./gradlew assembleDebug
```

APKs land in `app/build/outputs/apk/debug/`:

- `app-arm64-v8a-debug.apk` for 64-bit boxes
- `app-armeabi-v7a-debug.apk` for boxes with a 32-bit system (check below)
- `app-universal-debug.apk` for any box (larger)

The debug build has the app ID `io.github.lin8x.fluidtv.debug`, so it installs next to a release build. A release build (`./gradlew assembleRelease`) is minified and needs your own signing key.

The APK is about 21 MB per ABI. The largest parts are WireGuard's native library (about 3 MB, only loaded when used) and BouncyCastle (shrunk in release builds).

## Install with adb

On the TV: Settings › System › About, press OK on "Android TV OS build" seven times, then Developer options › USB debugging (and Network debugging) on.

```bash
adb connect 192.168.1.50:5555
```

```bash
adb shell getprop ro.product.cpu.abi
```

```bash
adb install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
```

Use the `armeabi-v7a` APK if the second command prints `armeabi-v7a`.

### Home button, the ADB way (Google TV)

```bash
adb shell cmd package set-home-activity io.github.lin8x.fluidtv.debug/io.github.lin8x.fluidtv.MainActivity
```

```bash
adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
```

To undo it: `adb shell pm enable com.google.android.apps.tv.launcherx`. For a release build drop `.debug` from the package name.

### Permissions some TVs hide

```bash
adb shell appops set io.github.lin8x.fluidtv.debug GET_USAGE_STATS allow
```

```bash
adb shell cmd notification allow_listener io.github.lin8x.fluidtv.debug/io.github.lin8x.fluidtv.service.NotifListener
```

```bash
adb shell appops set io.github.lin8x.fluidtv.debug MANAGE_EXTERNAL_STORAGE allow
```

```bash
adb shell settings put secure enabled_accessibility_services io.github.lin8x.fluidtv.debug/io.github.lin8x.fluidtv.service.HomeService
```

## The FluidTV server (optional)

A small Go service in `server/` that stores encrypted backups, relays encrypted sync changes between your TVs, hands a new TV its join ticket, shares a folder with your PC, and can fetch weather and update lists for your TVs. It never sees anything unencrypted.

```bash
cd server && docker compose up -d
```

```bash
docker compose logs fluidtv
```

The log shows the server code. The first TV connects without it; later TVs ask for it. The dashboard at `http://<server>:8686/` shows the code after you type it once, lists TVs and backups, and lets you send files to your TVs. The compose file uses host networking so TVs find the server by themselves (mDNS `_fluidtv._tcp`); without it, publish port 8686 and type the address on the TV.

API in short: `/api/ping`, `/api/register`, `/api/backups[/name]`, `/api/sync/{group}/{tv|tvs|log}`, `/api/join/{ticket}`, `/api/files[/raw]`, `/api/weather[/geo]`, `/api/update/releases`, `/api/crash`.

## F-Droid notes

- No Google Play Services, Firebase, Google libraries, analytics, ads or crash reporters. Google Drive backups use plain HTTPS and the user's own OAuth client, and only once a Drive place is added. `dependenciesInfo` is turned off so the APK carries no Google-signed dependency blob.
- All dependencies are free software from Google Maven and Maven Central: AndroidX and Compose, Coil, kotlinx, ZXing, BouncyCastle, WireGuard tunnel, zstd-jni, JSch, SMBJ, Apache Commons Net.
- Native libraries (WireGuard, zstd) come as prebuilt AARs from Maven Central. F-Droid may want them built from source; that is the main work left for an F-Droid submission. Tor is not bundled (Orbot is on F-Droid).
- `QUERY_ALL_PACKAGES` and `MANAGE_EXTERNAL_STORAGE` are used because a launcher has to list every app and a file manager has to see its folder.
- Bundled: Plus Jakarta Sans (SIL OFL 1.1).

## Project layout

```
app/src/main/java/io/github/lin8x/fluidtv/
  data/      settings as JSON trees, defaults and presets, encrypted store, apps, icon packs, crypto
  ui/        controller, theme, focus system, home modes, tiles, widgets, settings, onboarding, screens
  feature/   live data, Tor, VPN, backups and places, sync, phone remote, files, capture, updates
  service/   Accessibility (Home button), notification listener, screen recording
server/      Go companion server, Dockerfile, docker-compose.yml
design/      the HTML mockup (the spec)
```

Settings use the mockup's dotted keys (`e.shadow`, `pb.style`, `D.lockOn`), so presets, per-row resets and sync changes all work on the same paths.

## Tested

On a Google TV emulator (Android 16, x86_64): first-run setup, home with real apps, D-pad focus and focus memory, tile menu by holding OK, settings navigation and live theme changes, Who's watching?, Files, Network, System monitor, About, Browser and Phone screens; connecting to the Docker server with the server code, an encrypted backup to it (checked: unreadable ciphertext with the FLUIDBAK header), restoring that backup, and the phone remote (pairing, keys, file upload into Files › From phone). The server API was tested with curl (registration and server code, backups and pruning, sync log, auth, path traversal).

`./scripts/test.sh` runs 32 JVM tests (RFC and NIST known-answer vectors for AES-GCM, AES-GCM-SIV, Argon2id, X25519 and PBKDF2; tampered data and wrong passphrases rejected; v1 backups still readable; sync conflicts: offline edits, delete versus edit, clock skew, duplicates, restart mid-sync; update and backup rules), the server's Go tests, the scripts, and a smoke test of every APK and the server image.

Not yet tried on real hardware: the Home-button takeover on a real Google TV, Orbot, Google Drive, FTP, WireGuard, screen recording with sound, SFTP/SMB/WebDAV/S3 places, and sync between two real TVs.
