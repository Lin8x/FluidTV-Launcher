# Updating FluidTV

## The app

FluidTV checks for updates itself. Open **Settings › System › About and updates**:

- **Get updates from:** GitHub releases (the default), F-Droid (hands over to the F-Droid app,
  once FluidTV is listed there), or **My FluidTV server**, which fetches the release list and
  downloads for your TVs so the TV itself never contacts GitHub.
- **Update channel:** Stable, or Beta for pre-releases (`x.y.z-beta.N`).
- **Check for updates automatically:** off until you turn it on; then once a day. Nothing installs without you: FluidTV shows
  what's new and Android asks before it installs.
- **Check for updates through Tor:** goes through Orbot. If Orbot isn't running, the check fails
  instead of going out without Tor.

Before Android sees a downloaded APK, FluidTV checks it against the release's `SHA256SUMS`. A file
that doesn't match is deleted. Android then installs it only if it is signed with the same key as
the FluidTV already on the TV, so an update can't come from anyone else.

Other ways to update:

- **Obtainium** notices new GitHub releases and updates FluidTV for you.
- **adb:** `adb install -r FluidTV-arm64-v8a.apk` keeps your settings.
- **F-Droid** (coming soon) updates its own build. F-Droid signs its builds with its own key, so
  switching between a GitHub install and an F-Droid install means uninstalling first. Export a
  backup before you do.

## Going back to an older version

Android doesn't install an older version over a newer one. Make a backup, uninstall, install the
older APK from [all releases](https://github.com/Lin8x/FluidTV-Launcher/releases), and restore the
backup. Backups made by a newer FluidTV may not open in an older one; FluidTV says so instead of
guessing.

## The server

With Compose, from the folder with `docker-compose.yml`:

```bash
docker compose pull && docker compose up -d
```

The compose file names a version (`ghcr.io/lin8x/fluidtv-launcher:0.2.1`); change it to the new
version, or use `:latest`. Server data lives in the `fluidtv-data` volume and survives updates.
See [self-hosting.md](self-hosting.md).

## Uninstalling

See [installation.md › Uninstalling](installation.md#uninstalling). For the server:
`docker compose down` stops it; `docker compose down -v` also deletes its data (your stored
backups), which can't be undone.
