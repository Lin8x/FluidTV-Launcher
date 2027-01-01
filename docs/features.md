# Features

Everything FluidTV does. The [design mockup](../mockups/tv-launcher/) shows each screen; [decisions.md](decisions.md) covers what Android TV doesn't allow.

## Home screen

- Four layouts: Fluid (big top area and rows), X (flat labelled tiles), P (icons over full-screen art with category tabs), S (one big row with round shortcuts and profile avatars).
- Your real installed apps (TV banners where apps have them), favourites, categories you can add, rename, reorder, hide and remove, and smart categories (Recently used, Recently added, Most used, Games, All apps).
- Menu key or hold OK on any tile: favourites, move, edit icon and name (style, colour, symbol, artwork, your own photo, text on the tile, icon pack), add to category, app info, auto-start, keep in background, hide, tile size, uninstall. Back within 5 seconds undoes.
- 14 presets (Shelf, Cards, Channels, Flat, Orbit, Console, Bubbles, Glass, Neon, Minimal, Retro, Paper, Duotone, Mirror) and your own saved presets.
- Tiles: shape, size, corners (rounded, squircle, pill, circle, cut, leaf, sharp), shadows, borders, gloss and sheen, colour wash, grain, reflection, inner shadow, saturation and brightness; nine focus effects; progress bars for what is playing.
- Wallpapers: ambient colour from the selected app, solid colours, gradients, a built-in landscape, your own picture; effects (stars, mesh, patterns, bokeh, aurora, snow, rain, grid) with animations; blur, dim, vignette, tint, grain.
- Widgets in the top bar, the top area or a home row: profile, Bluetooth devices with battery, clock, notifications, weather (Open-Meteo, city only), network speed, now playing, calendar (from an iCal link), system, gaming PC (Wake-on-LAN), backup status, photo frame, secure connection.
- "Just the wallpaper" (Left past the first tile), screensaver (photos, your background or its own, clock, date, weather, your text, burn-in shift), quick panel, search across apps, settings and the web, All apps, web apps, photos in rows.

## Settings

Every group, section and row from the mockup, saved per profile or per TV, with search, per-row reset (Menu) and per-section reset.

## People and privacy

- Ten-step first-run setup and a replayable welcome tour.
- Profiles: owner, Kids (Android and web apps only), Guest (everything except apps you hide), and any you add. Profile pictures: a photo from this TV, a USB drive, your phone or Android's file picker, cropped with move and zoom, or one of 8 built-in avatars; stored encrypted on the TV and included in backups. Menu on a profile in Who's watching? edits it. Who's watching? at start, default profile.
- Lock with a PIN or password (typed twice), lock at start, after sleep or after idle time, optional erase after 10 wrong tries.
- Decoy home with its own PIN, its own apps and look, "always start in decoy", and a panic shortcut (hold Back 3 seconds).
- Settings encrypted at rest with an Android Keystore key; PINs stored only as salted PBKDF2 hashes; block screenshots of FluidTV; hide from recents; export your data; erase everything.

## System

- Files: a file manager for `Download/FluidTV` (and USB drives), with places for From PC, To PC, Downloads (what FluidTV Browser saved, new ones marked New), From phone, Screenshots and Backups, and copy, move, rename, new folder, multi-select, delete with undo, details, and opening files in the right app.
- Screenshots of any app (Accessibility, Android 11+) and screen recording (MediaProjection, H.264, the TV's own sound on Android 10+).
- Network screen (live traffic, data today and per app, devices, settings), System monitor (memory, storage, temperature, Free up memory), About with update checks.
- FluidTV Browser (WebView), made for the remote: in **Links** mode the arrows jump between links, buttons and text boxes with an accent ring (the page scrolls when there's nothing further; text boxes open the TV keyboard); **Pointer** mode moves a mouse pointer that speeds up while held, scrolls at the edges and clicks the toolbar at the top edge. Hold OK or press ⏯ to switch, keeping your place. Up at the top of a page opens the toolbar (back, forward, reload, address, text size, bookmark, pointer, downloads, tabs); Menu shows tabs, each remembering where you were. A progress bar shows while a page loads. Downloads (ordinary links, and files a page makes itself) go through the same connection and cookies as the page and land in Files › Downloads; the ⬇ panel lists them with progress and lets you open, pause, resume, retry, cancel or delete them, and keeps the list across restarts. Bookmarks, ad and tracker blocking, reader view, private mode.
- Secure connection: Tor through [Orbot](https://orbot.app) (FluidTV starts it and routes its own traffic, FluidTV Browser and web apps through Orbot's proxy; Orbot's VPN mode covers every app; FluidTV offers to install Orbot when it's missing), or your own WireGuard tunnel (from a `.conf` file or typed in), or your VPN app. Kill switch for FluidTV's own traffic.
- Home button: the Accessibility method (no computer) and the ADB method.

## Backups, sync and phone

- `.fluidbak` backups: the whole FluidTV state and your pictures, zstd-compressed and encrypted on the TV with a key only your TVs hold. Shown as a 32-word recovery key; optionally also unlockable with your PIN.
- Encryption for backups and sync, your choice in Settings › Encryption: **Standard** (default: AES-256-GCM, PBKDF2 for the PIN), **Strong** (AES-256-GCM-SIV with a key per file, Argon2id tuned to about a second on the box, hybrid post-quantum X25519 + ML-KEM-768 when a TV joins), or **Off** (compressed only). Every file records which one it used, so older backups always open. The master key lives in the Android Keystore, in StrongBox when the box has one.
- Backup places, as many as you like: FluidTV server, folder on the TV, USB drive, SFTP, FTP and FTPS, WebDAV, Nextcloud, SMB (Windows share), S3-compatible (Backblaze B2, Wasabi, MinIO, AWS), and Google Drive.
- Google Drive without Google Play Services: FluidTV uses Google's device sign-in (you confirm a code on your phone) and plain HTTPS calls to the Drive API, with your own OAuth client ID. No Google library is in the app, nothing contacts Google until you add a Drive place, and FluidTV can only see the files it made (`drive.file`). Every change, daily or weekly; keep the last 5, 30 or all.
- Several TVs in sync: per-TV encrypted change logs through your server (seconds) or a backup place (minutes); newest change wins (or this TV wins); each TV keeps its own network, VPN, Home method and storage; sync history with undo; add a TV with six words.
- Phone remote: scan the QR, or type the TV's address shown under it, and your phone opens a page served by the TV on your home network. Remote, typing into FluidTV, sending links and files, find my remote. No app, no account.
- Share files with your PC through the server's shared folder.

