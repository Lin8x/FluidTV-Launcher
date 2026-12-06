# Privacy

FluidTV is a home screen. It has no account, no ads, no analytics, no crash reporting service and
no Google Play Services, and it sells or shares nothing. This page lists everything that leaves
your TV, and when. In the app, **Settings › Privacy and security › Privacy › Privacy report**
shows FluidTV's own connections with your current settings.

## What stays on the TV

- Your profiles, profile pictures, home screen, looks and settings, encrypted with a key in the
  Android Keystore ([encryption.md](encryption.md)).
- Recently used apps, for the Continue row. You can turn it down or clear it.
- Screenshots and recordings you make, in `Download/FluidTV`.

## What leaves the TV, and when

| Connection | When | What it sends |
| --- | --- | --- |
| Weather ([Open-Meteo](https://open-meteo.com)) | Every 30 minutes while the weather widget or screensaver uses it. Off, or through your server, in settings | The city you typed, never your exact location |
| Calendar | Every 15 minutes, only if you paste an iCal link | A request to that link |
| Update checks | Only if you turn them on (once a day), or when you press **Check** | A request for the release list to GitHub, or to your own FluidTV server. Optionally through Tor |
| Your FluidTV server | When you connect one | Encrypted backups and sync changes, TV names, files you send to your PC |
| Backup places | Only the places you add | Encrypted backup files (or only compressed, if you chose **Off**) |
| Google Drive | Only after you add a Drive place | Google's device sign-in, then encrypted backup files. FluidTV can only see files it made |
| Phone remote | While a phone is paired | Nothing leaves your home network; the TV serves a small page to your phone |
| FluidTV Browser and web apps | When you open them | What any browser sends to the sites you visit. Ads and trackers are blocked by default |
| Crash reports | Only if you turn them on | A short error log (screen, error, version; never apps, names, photos or addresses) to your own server or a file |

**Offline mode** turns off everything that leaves your home network.

FluidTV never loads fonts or images from the web for its own screens; the font is bundled.

## Tor through Orbot

FluidTV doesn't ship Tor. It uses [Orbot](https://orbot.app) from the Guardian Project:

- FluidTV detects Orbot, offers to install it (a QR code to the download page), and starts it.
- FluidTV's own connections go through Orbot's SOCKS proxy (`127.0.0.1:9050`); FluidTV Browser and
  web apps go through its HTTP proxy (`127.0.0.1:8118`).
- With the **Kill switch** on, FluidTV's own traffic stops when Tor isn't ready instead of going out
  without it.
- For every app on the TV, turn on Orbot's **VPN mode**, and Android's **Always-on VPN** and **Block
  connections without VPN**.

You can also use your own WireGuard tunnel (a `.conf` file or typed in), or your VPN app.

## Permissions

FluidTV asks for each permission when a feature needs it, and **Settings › System › Permissions**
says what each one is for. A launcher needs to list all apps (`QUERY_ALL_PACKAGES`), and the file
manager needs its folder (`MANAGE_EXTERNAL_STORAGE`). Accessibility is used only for the Home
button, Back and Home from the phone remote, screenshots of other apps, the hold-Menu recording
shortcut and turning the screen off for the sleep timer.

## Your data, your call

- **Export:** **Settings › Privacy and security › Privacy › Export my data** saves everything
  FluidTV stores as one readable file.
- **Erase:** **Settings › System › Reset › Erase everything and start over** deletes it all from
  the TV.
- **Server data:** stored only on your server; `docker compose down -v` deletes it.
- Read the code: it's all in this repository.
