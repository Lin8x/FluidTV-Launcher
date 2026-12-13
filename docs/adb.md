# Setting FluidTV up from a computer (ADB)

Some things a TV only allows from a computer: lifting Android's "Restricted setting" block (so the
Accessibility switch stays on and FluidTV can use the Home button), and permissions some boxes
hide. It takes a few minutes, once. FluidTV shows the same steps, with your TV's address filled in,
in **Settings › Devices and linking › This TV › ADB from your PC**.

<p align="center">
  <img src="images/screen-adb-help.png" width="70%" alt="FluidTV's ADB screen: five numbered steps, the one command to paste with this TV's address filled in, a QR code to copy it, and the TV's address.">
</p>

**What is Network debugging?** A switch in the TV's Developer options that lets a computer on your
home Wi-Fi change the TV's settings. Nothing outside your network can use it, and the TV asks
before any new computer gets in. Turn it off again when you're done.

## On the TV (every computer)

1. **Settings › System › About.** Scroll to **Android TV OS build** and press OK on it 7 times,
   until the TV says you're a developer.
2. Go back to **Settings › System › Developer options** and turn on **Network debugging**.
   - No Network debugging? Turn on **Wireless debugging** instead. The script will ask you for the
     code it shows.
3. Write down the TV's IP address, in case the script asks: **Settings › Network & Internet ›**
   your Wi-Fi network. It looks like `192.168.1.50`.

## Linux

4. Open a terminal and paste this:

   ```bash
   curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash
   ```

   If it says adb isn't installed, it prints the command to install it (on Ubuntu or Debian:
   `sudo apt install adb`). Run that, then paste the line above again.
5. The script finds the TV by itself (or asks for the IP address from step 3).
6. A box appears on the TV: pick **Always allow from this computer**, then **OK**.
7. When the terminal says **Done. Press Home on your remote.**, press Home.

## Mac

4. Install adb once: open **Terminal** and paste this. It needs [Homebrew](https://brew.sh).

   ```bash
   brew install android-platform-tools
   ```

5. Then paste this:

   ```bash
   curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash
   ```

6. A box appears on the TV: pick **Always allow from this computer**, then **OK**.
7. When Terminal says **Done. Press Home on your remote.**, press Home.

## Windows

4. Install adb once: open **PowerShell** and paste this.

   ```powershell
   winget install Google.PlatformTools
   ```

5. Install [Git for Windows](https://git-scm.com/download/win) if you don't have it. It adds
   **Git Bash**.
6. Open **Git Bash** and paste this:

   ```bash
   curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash
   ```

7. A box appears on the TV: pick **Always allow from this computer**, then **OK**.
8. When Git Bash says **Done. Press Home on your remote.**, press Home.

No Git Bash? In PowerShell, run these one at a time, with your TV's IP address in the first line:

```powershell
$TV = "192.168.1.50"
```

```powershell
adb connect ${TV}:5555
```

```powershell
adb -s ${TV}:5555 shell appops set io.github.lin8x.fluidtv ACCESS_RESTRICTED_SETTINGS allow
```

```powershell
adb -s ${TV}:5555 shell settings put secure enabled_accessibility_services io.github.lin8x.fluidtv/io.github.lin8x.fluidtv.service.HomeService
```

```powershell
adb -s ${TV}:5555 shell settings put secure accessibility_enabled 1
```

That covers the Home button; the script also grants the other permissions.

**Seeing "more than one device/emulator"?** The emulator or another device is connected to this
computer too. Name the TV with `-s ${TV}:5555` (`-s $TV:5555` in bash) (as above), or run `adb disconnect` and close the
emulator. The setup script does this by itself.

## One command for every permission

The same script works on any number of devices. Run it with the TV (and anything else) connected:

```bash
./scripts/adb-setup.sh
```

It lists the connected devices, numbered with their model and address (an emulator next to the
TV shows up too). Type a number, `a` for all of them, or `n` to connect another one by its IP.
For each one it installs FluidTV if it isn't there (the newest release, checked against its
checksums), then grants everything the app asks for in its manifest and checks it, one ✓ or ✗
line each:

- Android's "Restricted setting" block (Android 13 and newer)
- Accessibility (the Home button) and notification access
- usage access, display over other apps, install unknown apps, all files access
- every runtime permission: media, nearby devices (Bluetooth), notifications, microphone…
- no battery optimisation
- FluidTV as the home app where the TV allows it. Google TV doesn't: the script then prints the
  command that makes FluidTV the only home app, filled in for your TV, like
  `curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash -s -- --ip 192.168.1.50 --replace`

Anything this Android version doesn't have is skipped, with a line saying so. It ends with
**Done. Press Home on your remote.** `./scripts/grant-permissions.sh` is the same script.

## Options

Add options after `| bash -s --` (not after `| bash` alone: then bash takes them, not the script).
Copy whole lines:

```bash
curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash -s -- --ip 192.168.1.50
```

```bash
curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash -s -- --ip 192.168.1.50 --replace
```

```bash
curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash -s -- --ip 192.168.1.50 --undo
```

```bash
curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash -s -- --all
```

| Option | What it does |
| --- | --- |
| `--ip 192.168.1.50` | Connect to this TV and set it up |
| `--serial NAME` | A device that's already connected, by its `adb devices` name |
| `--all` | Every connected device, one after the other |
| `--replace` | Also make Home always open FluidTV (turns Google TV's own home screen off) |
| `--undo` | Give Home back to Google TV |
| `--update` | Update FluidTV to the newest release (signature-checked), then restart it |
| `--restart` | Restart FluidTV, keeping its Accessibility (the Home button) on |
| `--apk FluidTV.apk` | Install a build from a file |
| `--yes` | Don't ask: install the newest release where FluidTV is missing |

The first line shows the script's version, like `FluidTV ADB setup (2026-12-13.2)`. Just after a
change GitHub can serve the old copy for up to 5 minutes; if the version looks old, wait and paste
the line again. From 0.2.6 the script is also attached to each release, at
`https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/adb-setup.sh`.

Every run ends with these commands filled in for the TV it just set up, so you can copy them from
there. From a clone of this repository it's `./scripts/adb-setup.sh --ip 192.168.1.50 --replace`
and so on.

If FluidTV isn't on the TV yet, the script offers to download the newest release for your TV,
checks it against the release's checksums and installs it.

## If FluidTV freezes or misbehaves

Paste one of these on the computer, with your TV's address:

Restart FluidTV (it keeps the Home button working; a plain `am force-stop` would switch FluidTV's
Accessibility off on Android 14):

```bash
curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash -s -- --ip 192.168.1.50 --restart
```

Update to the newest version (checked against the release signature, then restarted):

```bash
curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash -s -- --ip 192.168.1.50 --update
```

Put Google TV's home screen back:

```bash
curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash -s -- --ip 192.168.1.50 --undo
```

FluidTV's own ADB screen (**Settings › Devices and linking › This TV › ADB from your PC**) shows the
same three lines with the TV's address filled in.

## If something goes wrong

The script ends with one line saying what to do next. The usual ones:

- **"The TV refused the connection"**: Network debugging is off. Do step 2 again.
- **"Can't reach …"**: the address is wrong, or the computer is on another Wi-Fi network (a guest
  network, for example).
- **"The TV didn't allow it in time"**: run it again, and press OK on the TV when the box shows. No
  box? Turn Network debugging off and on again.
- **"Almost: … didn't stick"**: restart the TV (hold Power, then Restart) and run it again.

From a clone of this repository it's the same script: `./scripts/adb-setup.sh`.
