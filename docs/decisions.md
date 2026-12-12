# Design decisions

The clickable mockup in [`mockups/tv-launcher/`](../mockups/tv-launcher/) is the spec. The app builds what it
shows; where the mockup used sample data, the app uses your real apps, devices and files. This page
covers where Android TV doesn't allow something, and where the app differs from the mockup on
purpose.

## What Android TV doesn't allow, and what FluidTV does instead

- **Home button on Google TV.** Google TV hides the "default home app" choice. FluidTV catches the
  Home button with its Accessibility service and steps in front of the stock launcher. Google TV
  updates have broken this before, so the dependable way is ADB
  ([installation.md](installation.md#make-fluidtv-the-home-button)). On plain Android TV you pick
  FluidTV as the home app once.
- **Default home app on Google TV.** Google TV shows its Default home app list when an app asks
  for the Home role, but Home keeps opening its own launcher whatever you pick. FluidTV asks first
  (it works on plain Android TV), then falls back to Accessibility or ADB.
- **"Restricted setting".** Android 13+ blocks Accessibility for apps installed from a file, and
  Google TV has no "Allow restricted settings" menu to lift it. Apps can't read that block (it needs
  a system permission), so FluidTV checks how it was installed and shows the one-time ADB fix.
- **A way back.** Holding Home for 5 seconds hands Home back to the TV's own launcher, so a
  launcher problem never leaves you stuck.
- **Permission screens.** Some boxes hide the screens for Usage access, Notification access, All
  files access or Accessibility. FluidTV then shows the one-line ADB command that does the same.
- **Phone remote in other apps.** Android doesn't let an app press D-pad keys in other apps. Inside
  FluidTV the phone does everything; in other apps it can press Back and Home (through
  Accessibility). Typing from the phone goes into FluidTV's own text boxes.
- **Tor.** FluidTV uses Orbot instead of shipping its own Tor. Orbot is maintained by the Guardian
  Project and keeps Tor and its bridges current, and it's on F-Droid. FluidTV's own connections,
  FluidTV Browser and web apps go through Orbot's proxy; for every app, turn on Orbot's VPN mode.
- **Kill switch.** FluidTV can stop its own traffic when Tor isn't ready. For every app, turn on
  Android's "Always-on VPN" and "Block connections without VPN".
- **Stopping other apps.** A home screen may only clear cached background apps. Force-stop needs ADB.
- **Watch progress.** Android keeps other apps' "continue watching" data private, so progress bars
  show for whatever is playing now (from its media session).
- **Device list.** Android doesn't let apps list every device on your Wi-Fi; the Devices tab shows
  Bluetooth devices, your router, your server and your PC.
- **Calendar.** TV boxes have no calendar app, so the Calendar widget reads a private iCal (`.ics`)
  link you paste.
- **Sleep timer.** With Accessibility on it turns the screen off; otherwise it starts the
  screensaver.
- **Profile pictures from the TV.** Android TV answers the usual "open a file" request with a stub
  that only says "You don't have an app that can do this". FluidTV asks for any app that can pick
  an image instead (an installed file manager or Android's photo picker), and also offers the TV's
  Pictures folder, USB drives, your phone and 8 built-in avatars.

## Where the app differs from the mockup on purpose

- Updates are checked against the release's `SHA256SUMS`, and Android only installs an update
  signed with the same key as the installed app. There is no separate GPG check on the TV.
- "Ask before a new app uses the internet", "random device address" and per-app blocking would need
  the VPN slot or system access; they are left out or point to Android's own settings.
- Notification mirroring from phones, clipboard sharing and "wake the TV from your phone" aren't
  built.

## Other choices

- **No Google Play Services.** Google Drive uses Google's device sign-in and plain HTTPS, with your
  own OAuth client, so FluidTV stays F-Droid-friendly and contacts Google only if you add Drive.
- **Encryption is a choice.** Standard (AES-256-GCM) is the default because it's fast on 1-2 GB
  boxes; Strong adds AES-GCM-SIV, Argon2id and post-quantum key exchange for people who want it;
  Off exists for backups that never leave your own disks. See [encryption.md](encryption.md).
- **One app module.** Low-RAM boxes benefit from a small APK and a single process; the release APK
  is about 4 MB per ABI.
- **Focus never changes colours** (0.2.5, after feedback on the onn). The mockup's "Match app"
  accent and the background that took the focused app's colours made every press look different.
  Focus is now always the same: a 1.06 grow, your accent ring and a soft shadow. "Match app" is
  gone (profiles that used it get the first accent, once), and the background tint is the opt-in
  **Appearance › Look › Tint the background with the focused app**, off by default.
- **One left edge for every Home row.** Rows, widgets, row titles and the top area share one inset
  (`HOME_INSET`). A row scrolls only when the focused tile would pass the right inset, and then by
  whole tiles, so the leftmost tile always sits on the inset; a row you leave slides back to its
  first tile.
