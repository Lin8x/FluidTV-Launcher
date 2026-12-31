<div align="center">

<img src="docs/images/logo.svg" width="112" height="112" alt="FluidTV logo: a TV screen with a wave, on a purple-to-blue rounded square">

# FluidTV Launcher

**Your TV's home screen, without the ads.**

A fast, private home screen for Android TV and Google TV, made for low-RAM boxes.<br>No ads, no account, no tracking, no Google Play Services. Your apps, your look, your backups.

<a href="https://github.com/Lin8x/FluidTV-Launcher/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/Lin8x/FluidTV-Launcher?label=release&color=6a3cf5&style=for-the-badge"></a> <a href="LICENSE"><img alt="License: Apache-2.0" src="https://img.shields.io/badge/license-Apache--2.0-2fa6e8?style=for-the-badge"></a> <img alt="No ads" src="https://img.shields.io/badge/no-ads-e0467c?style=for-the-badge"> <img alt="No account, no tracking" src="https://img.shields.io/badge/no%20account-no%20tracking-25c08f?style=for-the-badge"><br><a href="https://github.com/Lin8x/FluidTV-Launcher/releases"><img alt="Downloads" src="https://img.shields.io/github/downloads/Lin8x/FluidTV-Launcher/total?label=downloads&style=flat-square"></a> <a href="https://github.com/Lin8x/FluidTV-Launcher/actions/workflows/ci.yml"><img alt="CI status" src="https://img.shields.io/github/actions/workflow/status/Lin8x/FluidTV-Launcher/ci.yml?branch=main&label=CI&style=flat-square"></a> <a href="LICENSE"><img alt="License: Apache-2.0" src="https://img.shields.io/github/license/Lin8x/FluidTV-Launcher?style=flat-square"></a>

<br>

<a href="#android"><img src="docs/images/get-android.svg" height="56" alt="Get it for Android TV and Google TV"></a> <a href="#docker-and-self-hosting"><img src="docs/images/get-docker.svg" height="56" alt="Run the FluidTV server with Docker"></a><br><a href="https://github.com/Lin8x/FluidTV-Launcher/releases"><img src="docs/images/get-releases.svg" height="56" alt="All releases and downloads"></a>

</div>

<br>

<p align="center">
  <img src="docs/images/card-1.webp" width="32%" alt="Your TV, without the ads. Turn it on and see your own apps.">
  <img src="docs/images/card-2.webp" width="32%" alt="Everyone gets their own screen. A profile each, with a PIN if you like.">
  <img src="docs/images/card-3.webp" width="32%" alt="Change all of it. Rows, tiles, backgrounds and the app that opens first.">
  <br><sub>From the design mockup, with sample data.</sub>
</p>

**Contents:** [Overview](#overview) · [Features](#features) · [Installation](#installation) ([Android TV and Google TV](#android) · [Docker](#docker-and-self-hosting)) · [Updating and uninstalling](#updating-and-uninstalling) · [Verifying downloads](#verifying-downloads) · [Sync](#sync) · [Backups](#backups) · [Encryption and privacy](#encryption-and-privacy) · [Why I made this](#why-i-made-this) · [Building from source](#building-from-source) · [Documentation](#documentation) · [Contributing](#contributing) · [Security](#security) · [License](#license)

<br>

# Overview


You sit down, turn on the TV, and the first thing you see is an ad for a show you've never heard of. Your own apps are a row further down. You paid for the box, but its home screen works for somebody else: it's full of "recommended" shows, and on a cheap box all of that makes it slow.

FluidTV replaces it with a home screen that has your apps on it, and opens fast.

<p align="center">
  <img src="docs/images/screen-home.png" width="900" alt="The FluidTV home screen: a top bar with profile, Bluetooth, weather, notifications and clock; a large preview of the selected app, Jellyfin, with its progress; then a Favourites row and a Continue row of colourful app tiles. Sample data from the design mockup.">
</p>

An optional **FluidTV server** (Docker) keeps encrypted backups, syncs several TVs, and shares files
with your PC.

<br>

# Features


<p align="center">
  <img src="docs/images/how-it-works.svg" width="600" alt="A TV screen full of ads. The ads fall away and rows of your own apps pop up in their place.">
</p>

<table>
<tr>
<td width="50%" valign="top"><h3>🏠 See only your apps</h3>No ads and no pushed shows.</td>
<td width="50%" valign="top"><h3>⚡ Fast on cheap boxes</h3>The whole app is about 4 MB.</td>
</tr>
<tr>
<td width="50%" valign="top"><h3>👪 A profile for everyone</h3>One for kids and one for guests too.</td>
<td width="50%" valign="top"><h3>🎨 Make it look good</h3>14 looks, or build your own.</td>
</tr>
<tr>
<td width="50%" valign="top"><h3>📱 Use your phone as the remote</h3>Scan a code and type with ease.</td>
<td width="50%" valign="top"><h3>🌤️ See more at a glance</h3>Clock, weather, music and more.</td>
</tr>
<tr>
<td width="50%" valign="top"><h3>🔒 Lock your profile</h3>With a PIN or a password.</td>
<td width="50%" valign="top"><h3>💾 Keep your setup safe</h3>Locked backups to your own server.</td>
</tr>
</table>

<details>
<summary><b>See every feature</b></summary>
<br>

- **Your apps, nothing else.** No sponsored rows, no autoplaying trailers, no account to sign in to.
- **Fast on cheap boxes.** Built for 1–2 GB boxes like the onn 4K. The release APK is about 4 MB.
  Lite mode turns itself on for boxes with about 1 GB of memory.
- **Make it look like you.** Four layouts, 14 presets, tiles, wallpapers and widgets you can change
  down to the shadow.
- **Profiles for everyone** with their own picture, layout and look, plus a Kids profile, a Guest
  profile, a PIN lock and a decoy home.
- **Private by design.** No ads, analytics or Google Play Services. Backups and sync are encrypted
  on the TV before they leave it, and Tor is one switch away through Orbot.

- **Home screen:** four layouts (Fluid, X, P, S), your real apps with TV banners, favourites and
  categories you arrange, smart rows (Recently used, Most used, Games), and a tile menu on Menu or a
  long press of OK, with undo.
- **Looks:** 14 presets and your own; tile shapes, corners, shadows, gloss, reflections and nine focus
  effects; wallpapers from colours and gradients to your own picture, with stars, aurora, snow or
  rain.
- **Widgets:** clock, weather (your city only), Bluetooth devices with battery, notifications, now
  playing, network speed, calendar (iCal), photo frame, gaming PC (Wake-on-LAN) and more.
- **Profiles:** pictures from the TV (Android's file picker or file manager), your phone, a USB drive
  or 8 built-in avatars, with move and zoom; Kids and Guest profiles; PIN or password lock; a decoy
  home with a panic shortcut.
- **Built-in tools:** a file manager for `Download/FluidTV` and USB drives, screenshots and screen
  recording, a Network screen, a System monitor, and FluidTV Browser with ad and tracker blocking.
- **Phone remote:** scan the QR code, or type the TV's address shown under it, and your phone becomes
  a remote and keyboard. Send links and files to the TV. No app, no account.
- **A guided setup** with an animated picture for every step: your name, people, the Home button,
  permissions (Back goes to the one before, any can be asked again), layout, look, the remote,
  a lock, and your server and phone.
- **Devices and linking:** link your FluidTV server, phone and PCs with a code you compare on both
  screens; see each one's status, test the connection step by step, or remove it. Steam Link setup
  wakes your gaming PC first (Moonlight works too). **This TV** shows its address and the ADB steps.
- **Nothing selected:** Left past the first tile clears the focus and shows a greeting over your
  wallpaper; Right picks something again.
- **Backups, sync and encryption:** see below.

</details>

<p align="center">
  <img src="docs/images/screen-settings.png" width="49%" alt="Settings opened over the home screen: search, Appearance, Home screen, Profiles, Notifications and phone, Privacy and security, System. Sample data from the design mockup.">
  <img src="docs/images/screen-avatars.png" width="49%" alt="Picture for Me: tabs This TV, Phone, USB drive and Avatars, with eight built-in animal avatars: Fox, Bear, Frog, Owl, Bunny, Lion, Robot and Alien. Built into FluidTV, nothing to download.">
</p>

<p align="center">
  <img src="docs/images/screen-network.png" width="49%" alt="The Network screen: live traffic graph, data used today with 214 trackers blocked, the TV's address and connection, and the Secure connection switch. Sample data from the design mockup.">
  <img src="docs/images/screen-profiles.png" width="49%" alt="Who's watching?: three profiles, Me with a frog avatar, Kids and Guest, and the hint to press Menu on a profile to change its picture.">
</p>

[Every feature →](docs/features.md)

<br>

# Installation

Free. No account. No ads. Pick where to install it.

<p align="center">
  <a href="#android"><img src="docs/images/get-android.svg" height="60" alt="Get it for Android TV and Google TV"></a>
  <a href="#docker-and-self-hosting"><img src="docs/images/get-docker.svg" height="60" alt="Run the FluidTV server with Docker"></a>
</p>

<p align="center">
  <a href="https://github.com/Lin8x/FluidTV-Launcher/releases"><img src="docs/images/get-releases.svg" height="60" alt="All releases and downloads"></a>
</p>

<p align="center">
  <a href="#obtainium"><img src="docs/images/get-obtainium.svg" height="60" alt="Get it with Obtainium"></a>
  <a href="#f-droid"><img src="docs/images/store-fdroid.svg" height="60" alt="Coming soon to F-Droid"></a>
</p>

## Android

For Android TV and Google TV boxes with Android 8.0 or newer. Pick one:

<p align="center">
  <a href="https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/FluidTV-universal.apk"><img src="docs/images/get-github.svg" height="60" alt="Download the APK from GitHub"></a>
  <a href="#obtainium"><img src="docs/images/get-obtainium.svg" height="60" alt="Get it with Obtainium"></a>
</p>

- **From GitHub:** download the APK for your box, copy it to a USB drive (or download it on the TV),
  and open it with a file manager on the TV. Allow that app to install unknown apps if the TV asks.
  - [`FluidTV-universal.apk`](https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/FluidTV-universal.apk) works on any box. Pick it if you aren't sure.
  - [`FluidTV-arm64-v8a.apk`](https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/FluidTV-arm64-v8a.apk) for 64-bit systems, smaller.
  - [`FluidTV-armeabi-v7a.apk`](https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/FluidTV-armeabi-v7a.apk) for 32-bit systems (many low-RAM boxes), smaller.
  - [`FluidTV-x86_64.apk`](https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/FluidTV-x86_64.apk) for the Android TV emulator.
- **With adb from a computer:** turn on **Developer options › USB debugging** (and **Network
  debugging**) on the TV (press OK seven times on **Settings › System › About › Android TV OS
  build**), then, with your TV's address:

  ```bash
  TV=192.168.1.50
  ```

  ```bash
  adb connect $TV:5555
  ```

  ```bash
  adb -s $TV:5555 shell getprop ro.product.cpu.abi
  ```

  ```bash
  adb -s $TV:5555 install -r FluidTV-arm64-v8a.apk
  ```

  Use the APK that matches what the second command prints (`arm64-v8a` or `armeabi-v7a`). `-s`
  names the TV, so it works with an emulator connected too. Easier: the setup script below
  installs FluidTV and grants every permission in one go.
- <a id="obtainium"></a>**With Obtainium:** [Obtainium](https://github.com/ImranR98/Obtainium)
  installs FluidTV from GitHub and keeps it updated. In Obtainium choose **Add app**, paste
  `https://github.com/Lin8x/FluidTV-Launcher`, and set **Filter APKs by regular expression** to
  `^FluidTV-universal\.apk$`. Or open
  [this link](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.lin8x.fluidtv%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FLin8x%2FFluidTV-Launcher%22%2C%22author%22%3A%22Lin8x%22%2C%22name%22%3A%22FluidTV%20Launcher%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%20%5C%22%5EFluidTV-universal%5C%5C%5C%5C.apk%24%5C%22%7D%22%7D)
  on a device with Obtainium (it goes through a page on Obtainium's website).
- <a id="f-droid"></a>**F-Droid:** coming soon. FluidTV has no Google Play Services, Google
  libraries, analytics or ads, and Google Drive backups work without them (plain HTTPS with your own
  OAuth client, only once you add a Drive place). [F-Droid notes →](docs/installation.md#f-droid)

### Try it on your PC first

`./scripts/emulator.sh` sets up an Android TV emulator like an onn 4K box (Google TV 14, 2 GB,
1080p), starts it and installs FluidTV. `--fresh` starts the first-run setup again, and
`--restricted` makes Android treat FluidTV like a USB install, so you can see the Accessibility
block below. Details in [docs/building.md](docs/building.md#try-it-in-the-emulator).

### Home button

Setup's **Make Home open FluidTV** step asks Android first. Plain Android TV then makes FluidTV
the home app. Google TV shows its **Default home app** list but still opens its own launcher on
Home, so FluidTV takes the Home button another way (**Settings › System › Home button**):

- **Accessibility (no computer):** set **Method** to **Accessibility** and turn on FluidTV in
  Android's Accessibility settings. FluidTV then catches the Home button. Google TV updates have
  broken this before.
- **ADB (dependable):** from a computer, make FluidTV the home app and turn off the stock launcher.
  Paste this in a terminal; it finds the TV by itself and tells you what to press:

  ```bash
  curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash -s -- --replace
  ```

  FluidTV frozen? `curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash -s -- --ip <TV address> --restart`; newest version: the same with `--update`.
  To give Home back to Google TV: `curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash -s -- --undo`. Step by step for Linux, Mac and Windows:
  [docs/adb.md](docs/adb.md).

**If the Accessibility switch turns itself off** (it did on the onn): Android 13 and newer block
Accessibility for apps installed from a USB drive, a browser or a file manager ("restricted
setting"). Phones have an "Allow restricted settings" menu; Google TV doesn't. FluidTV notices and
shows the one-time fix, with a QR code. From a computer on the same Wi-Fi it's one command, which
also grants every permission FluidTV can use, checking each one ([step by step](docs/adb.md)). With
several devices connected (say an emulator next to the TV) it lists them to pick from, or `a` for all:

```bash
curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash
```

<p align="center">
  <img src="docs/images/screen-restricted-fix.png" width="70%" alt="FluidTV's screen Android blocked Accessibility for FluidTV: why it happens, the steps to turn on network debugging, the three adb commands, a QR code to copy them, and buttons Done, Try Android's switch anyway and Use the ADB home instead.">
</p>

**Stuck?** Hold Home for 5 seconds: FluidTV lets go of the Home button and opens the TV's own
home screen. **Settings › System › Home button › Take the Home button back** undoes it.
[More, including the hidden permissions →](docs/installation.md#make-fluidtv-the-home-button)

## Docker and self-hosting

The FluidTV server is optional. It keeps your TVs' encrypted backups, syncs several TVs live,
keeps your phone and PCs linked while the TV is off, shares a folder with your PC, and can fetch
weather and updates for your TVs. It never sees anything unencrypted. **Port 8686** (HTTPS and
HTTP). Runs on Docker (amd64 and arm64; a Raspberry Pi is plenty), Linux, macOS and Windows.

<p align="center">
  <a href="docs/self-hosting.md"><img src="docs/images/get-docker.svg" height="60" alt="Run the FluidTV server with Docker"></a>
  <a href="https://github.com/Lin8x/FluidTV-Launcher/releases/latest"><img src="docs/images/get-github.svg" height="60" alt="Download the server for Linux, macOS or Windows from GitHub"></a>
</p>

In three commands, with Docker on Linux:

```bash
docker run -d --name fluidtv --restart unless-stopped --network host -v fluidtv:/data ghcr.io/lin8x/fluidtv-launcher
```

```bash
docker logs fluidtv
```

```bash
docker exec fluidtv fluidtv-server status
```

The log starts with `FluidTV server listening on https://<your computer>:8686 · pair code …`.
On the TV: **Settings › Devices and linking › Link a device**.

- **Without Docker (Linux or macOS):** installs it as a service, checked against the signed release:

  ```bash
  curl -fsSL https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/install.sh | sh -s -- --server
  ```

- **Windows:** unzip [`FluidTV-Server-Windows-amd64.zip`](https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/FluidTV-Server-Windows-amd64.zip)
  and run `fluidtv-server.exe install` from an administrator terminal.
- **Linux packages:** [`.deb`](https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/FluidTV-Server-Linux-amd64.deb),
  [`.rpm`](https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/FluidTV-Server-Linux-amd64.rpm)
  (arm64 too), with a hardened systemd service.
- **Compose, Portainer, Unraid, TrueNAS, CasaOS:** [`server/compose.yaml`](server/compose.yaml) and the
  templates in [`deploy/`](deploy/).
- **Health:** `/healthz`, `/readyz`, optional `/metrics`; the image's health check makes `docker ps` show `healthy`.

[Full self-hosting guide, settings, HTTPS and reverse proxies →](docs/self-hosting.md)

## Updating and uninstalling

- **The app:** **Settings › System › About and updates** checks GitHub (or your own server, or
  F-Droid once it's listed), optionally once a day and optionally through Tor. Every download is
  checked against the release's signed checksums, and Android installs only updates signed with the
  same key. Obtainium and `adb install -r` work too. [More →](docs/updating.md)
- **The server:** `docker compose pull && docker compose up -d`. Its data stays in the
  `fluidtv-data` volume.
- **Uninstalling:** make a backup first if you want your settings. If you used the ADB Home method,
  run `adb -s <TV address>:5555 shell pm enable com.google.android.apps.tv.launcherx`, then uninstall FluidTV like any
  app (or `adb uninstall io.github.lin8x.fluidtv`). For the server, `docker compose down`; adding
  `-v` also deletes its data, which can't be undone.

<br>

# Verifying downloads

Every release is built and signed by GitHub Actions:

- `SHA256SUMS` lists every file and is signed with the OpenPGP release key "FluidTV Launcher
  Releases" ([docs/release-key.asc](docs/release-key.asc)), fingerprint
  `4C91 C21A 61E0 B3EA 1EF9  2229 9374 D3E3 1E70 7A2F`.
- APKs are signed with the certificate whose SHA-256 is
  `DC:51:93:32:BC:E5:8D:D9:15:BB:67:46:2D:B6:67:1E:46:E8:3A:57:F6:D4:35:3F:77:9D:A0:2D:E6:FC:37:16`.
- The server image is signed with Sigstore cosign (keyless) by the release workflow.

```bash
./scripts/verify.sh FluidTV-arm64-v8a.apk
```

```bash
./scripts/verify.sh --image ghcr.io/lin8x/fluidtv-launcher:latest
```

[How to check any download, by hand too →](docs/verify.md)

<br>

# Sync

Several TVs can share one setup. Change something on one and the others follow: live (about a second,
one quiet open connection to your server), or every 10 seconds up to once a day, or only when you
press Sync now. Without a server, backup places such as a NAS sync at most every minute.

- **Add another TV** with six words, typed on the new TV during setup.
- **Choose what syncs.** Each TV keeps its own Wi-Fi and VPN, Home button method, storage and name.
- **Conflicts are handled:** different changes merge; for the same thing, the newest change wins
  (or "this TV wins"), and the other version stays in **Sync history**, where you can undo it.
- **End-to-end encrypted** with a key only your TVs have. The server only passes ciphertext along.

[How sync works →](docs/backups.md#sync-between-tvs)

# Backups

One small `.fluidbak` file with everything (profiles and pictures, layouts, looks, settings),
compressed and encrypted on the TV, on every change, daily or weekly. Keep the last 5, the last 30
or all of them.

Send them to as many places as you like, each with **Test connection**: your FluidTV server, a
folder on the TV, a USB drive, SFTP, **FTP and FTPS**, WebDAV and Nextcloud, SMB (Windows shares
and NAS), S3-compatible storage (Backblaze B2, Wasabi, MinIO, AWS) and **Google Drive**, which works
without Google Play Services. A 32-word recovery key (or your PIN) opens your backups on a new TV,
and backups from older versions always open.

[Backups and restoring →](docs/backups.md)

# Encryption and privacy

- **Your choice of encryption** for backups and sync, in **Settings › Privacy and security ›
  Encryption**:
  - **Standard** (the default): AES-256-GCM.
  - **Strong:** AES-256-GCM-SIV with a new key for every file, Argon2id tuned to about a second on
    your box, and post-quantum hybrid X25519 + ML-KEM-768 keys when a TV joins.
  - **Off:** compressed only, for backups that stay on your own disks.

  Every file records which one it used. Keys live in the Android Keystore, in StrongBox when the box
  has one. [Algorithms, keys and file format →](docs/encryption.md)
- **On your server, too:** device names, the sync TV list and the shared folder (names and
  contents) are encrypted at rest, and every TV proves it holds its own Keystore signing key when
  it connects, so a copied key alone gets nowhere.
- **Tor through [Orbot](https://orbot.app).** FluidTV detects Orbot, offers to install it, starts
  it, and sends its own traffic, FluidTV Browser and web apps through it. A kill switch stops
  FluidTV's traffic if Tor isn't ready; Orbot's VPN mode covers every app. WireGuard and your own VPN
  app work too.
- **No telemetry.** No analytics, ads, crash-reporting services or Google Play Services. Weather sends
  your city only; update checks are off until you turn them on; crash logs go only to your own server
  or a file, and only if you ask. **Offline mode** turns off everything that leaves your home network.

[Everything that leaves your TV, and when →](docs/privacy.md)

<br>

# Why I made this

You pay for the TV box, you turn it on, and it shows you an ad. I wanted a TV that opens on your own apps.

In 2022 a man told Tim Cook that he couldn't send his mum certain videos, because he had an iPhone and she didn't, and asked if Apple would fix it. Cook's answer was ["Buy your mom an iPhone."](https://www.npr.org/2022/09/08/1121756012/iphone-android-text-message-green-blue-tim-cook) Apple had already talked about this in private. Years before, one of its executives [wrote in an email](https://www.theverge.com/2021/4/9/22375128/apple-imessage-android-eddy-cue-emails-epic-deposition) that putting iMessage on Android would make it easier for iPhone families to give their kids Android phones. The green bubble was a decision, and it sells iPhones.

Samsung does its own version of this. It ran ads making fun of Apple for taking away the headphone jack, and when it took away its own, it [quietly took the ads down](https://appleinsider.com/articles/19/08/08/samsung-removes-ads-mocking-apple-after-removing-headphone-jack).

After a while you see it everywhere. Your phone or your app won't do some ordinary thing, and you assume it must be hard. Usually it isn't. Somebody worked out that they'd make more money if you couldn't. That bothers me, because tech is the one place where a person with an idea can make almost anything, and most people only ever get to see the fences. You should have some of that freedom too.

So I want there to be free, open source versions of the apps we use every day. They should be safe, with all the code out in the open so anyone can check it. You should be able to back them up, and they should feel good enough that you'd put them on your mum's phone. I build them with AI because that's the quickest way for me to get an app to that point, keep it free, and still add the things people ask for. If something is missing or broken, [tell me](https://github.com/Lin8x/FluidTV-Launcher/issues).

If you'd like to help me keep going, you can [support me on PayPal](https://paypal.me/parprogrammer) (@parprogrammer). The apps stay free either way.

<br>

# Building from source

```bash
./scripts/setup.sh            # JDK 17+ and the Android SDK, no sudo
./scripts/doctor.sh           # checks your setup and says how to fix anything missing
./scripts/build.sh android    # the APKs, into dist/
./scripts/build.sh server     # the server for Linux, amd64 and arm64
./scripts/build.sh docker     # the server image
./scripts/dev.sh android      # install on a connected TV and stream its log
./scripts/emulator.sh         # an onn-like Google TV emulator with FluidTV on it
./scripts/adb-setup.sh        # set FluidTV up on a TV from your computer (finds it by itself)
./scripts/test.sh             # every test
./scripts/check.sh            # lint and every test, like CI
```

The server also builds as static Linux binaries (amd64 and arm64). More in
[docs/building.md](docs/building.md) and [scripts/README.md](scripts/README.md).

# Documentation

| | |
|---|---|
| 📺 [Features](docs/features.md) | Everything FluidTV does |
| 📦 [Installation](docs/installation.md) | Every way to install it, the Home button, hidden permissions, uninstalling |
| 🔌 [ADB from a computer](docs/adb.md) | Numbered steps for Linux, Mac and Windows: one command sets the TV up |
| 🔄 [Updating](docs/updating.md) | Updates for the app and the server, channels, going back |
| 💾 [Backups and sync](docs/backups.md) | Backup places, Google Drive, restoring, sync between TVs |
| 🏠 [Self-hosting](docs/self-hosting.md) | The FluidTV server: Compose, Portainer, binaries, settings |
| 🛡️ [Privacy](docs/privacy.md) | What leaves your TV, and when; Tor through Orbot |
| 🔐 [Encryption](docs/encryption.md) | Algorithms, keys, file format, known gaps |
| ✅ [Verifying downloads](docs/verify.md) | Fingerprints, checksums and signatures |
| 🧱 [Building from source](docs/building.md) | Building, testing, project layout |
| 🧭 [Design decisions](docs/decisions.md) | What Android TV doesn't allow, and why things are the way they are |
| 📝 [Changelog](CHANGELOG.md) | What changed in each version |

The clickable mockup the app is built from is in [mockups/tv-launcher/](mockups/tv-launcher/).

Built with <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-7F52FF?logo=kotlin&logoColor=white"> <img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white"> <img alt="Go" src="https://img.shields.io/badge/Go-00ADD8?logo=go&logoColor=white"> <img alt="Docker" src="https://img.shields.io/badge/Docker-2496ED?logo=docker&logoColor=white">

# Contributing

Everyone is welcome, and you don't have to write code to help.

| | |
|---|---|
| 🐛 **Report a bug** | [Open an issue](https://github.com/Lin8x/FluidTV-Launcher/issues/new/choose) with what you did and what happened. |
| 💡 **Suggest an idea** | [Open an issue](https://github.com/Lin8x/FluidTV-Launcher/issues/new/choose) and tell us what you'd like. |
| 📺 **Test on your TV box** | Try new releases and tell us what works on your box: the Home button, Orbot, backup places. |
| 🧑‍💻 **Write code** | Fix a bug or build a feature, then open a pull request. |

Fork the repo, run `./scripts/setup.sh`, make your change, run `./scripts/check.sh`, and open a pull
request (add a screenshot for screen changes, with made-up data). Read
[CONTRIBUTING.md](CONTRIBUTING.md) and the [code of conduct](CODE_OF_CONDUCT.md).

# Security

Found a security problem? Please report it privately, as described in [SECURITY.md](SECURITY.md).
FluidTV has no telemetry and no crash-reporting service.

# License

FluidTV Launcher is free and open source under the [Apache License 2.0](LICENSE). Third-party
notices: [NOTICE](NOTICE).

<div align="center">
<br>
<img src="docs/images/logo.svg" width="40" alt=""><br>
<sub>Made for everyone tired of ads on their TV.</sub>
</div>
