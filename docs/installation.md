# Installing FluidTV

FluidTV runs on Android TV and Google TV boxes with Android 8.0 or newer (the onn 4K, Chromecast
with Google TV, Nvidia Shield, Fire-free Android TV boxes and so on). The FluidTV server is
optional and runs anywhere Docker does; see [self-hosting.md](self-hosting.md).

- [Which APK?](#which-apk)
- [Install from a USB drive or the TV's browser](#install-from-a-usb-drive-or-the-tvs-browser)
- [Install with adb from a computer](#install-with-adb-from-a-computer)
- [Install with Obtainium](#install-with-obtainium)
- [F-Droid](#f-droid)
- [Make FluidTV the Home button](#make-fluidtv-the-home-button)
- [Permissions some TVs hide](#permissions-some-tvs-hide)
- [Uninstalling](#uninstalling)

## Which APK?

Every release has the same file names, so these links always give the newest one:

| File | For |
| --- | --- |
| [`FluidTV-arm64-v8a.apk`](https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/FluidTV-arm64-v8a.apk) | Most TV boxes from the last few years (64-bit) |
| [`FluidTV-armeabi-v7a.apk`](https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/FluidTV-armeabi-v7a.apk) | Boxes with a 32-bit system, including many low-RAM ones |
| [`FluidTV-universal.apk`](https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/FluidTV-universal.apk) | Any box; larger. Pick this if you aren't sure |
| [`FluidTV-x86_64.apk`](https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/FluidTV-x86_64.apk) | The Android TV emulator |

Many boxes run a 32-bit system on a 64-bit chip. To be sure, run
`adb shell getprop ro.product.cpu.abi` (see below): it prints `arm64-v8a` or `armeabi-v7a`.

## Install from a USB drive or the TV's browser

1. Download the APK on your computer, copy it to a USB drive, and plug the drive into the TV. Or
   download it on the TV with a browser.
2. Open it with a file manager on the TV (FluidTV's own Files screen works once it's installed;
   for the first install use any file manager, such as Material Files from F-Droid).
3. If the TV asks, allow that app to install unknown apps, then choose **Install**.

## Install with adb from a computer

On the TV: **Settings › System › About**, press OK on **Android TV OS build** seven times, then turn
on **Developer options › USB debugging** (and **Network debugging** where the box has it). Find
the TV's address in **Settings › Network**. On the computer (with
[platform-tools](https://developer.android.com/tools/releases/platform-tools)):

```bash
adb connect 192.168.1.50:5555
```

```bash
adb shell getprop ro.product.cpu.abi
```

```bash
adb install -r FluidTV-arm64-v8a.apk
```

Accept the prompt on the TV the first time. `-r` keeps your settings when you install a newer
version.

## Install with Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) installs FluidTV straight from GitHub releases
and keeps it updated. In Obtainium choose **Add app**, paste
`https://github.com/Lin8x/FluidTV-Launcher`, and set **Filter APKs by regular expression** to
`^FluidTV-universal\.apk$` (or `^FluidTV-arm64-v8a\.apk$` / `^FluidTV-armeabi-v7a\.apk$` for
the smaller ones). The **Get it on Obtainium** button in the README does the same through a page
on Obtainium's website.

## F-Droid

Coming soon. FluidTV is built to be accepted by F-Droid:

- No Google Play Services, Firebase, Google libraries, analytics, ads or crash reporters.
  Google Drive backups use Google's device sign-in and plain HTTPS calls to the Drive API with
  your own OAuth client, and only once you add a Drive place.
- All dependencies are free software from Google Maven and Maven Central.
- `dependenciesInfo` is off, so the APK carries no Google-signed dependency blob.
- WireGuard and zstd come as prebuilt native libraries from Maven Central; F-Droid may want them
  built from source, which is the main work left for the submission. Tor isn't bundled (Orbot is
  on F-Droid).

F-Droid builds are signed by F-Droid, so you can't update a GitHub install from F-Droid or the
other way round without uninstalling first (export a backup before you do).

## Make FluidTV the Home button

**Plain Android TV:** press Home once after installing and choose FluidTV as the home app.

**Google TV** hides that choice. Two ways:

- **Accessibility (no computer).** In FluidTV, open **Settings › System › Home button**, set
  **Method** to **Accessibility** and choose **Set FluidTV as the default launcher**, which takes
  you to Android's Accessibility settings to turn FluidTV on. FluidTV then
  catches the Home button and steps in front of the stock launcher. Google TV updates have broken
  this method before.
- **ADB (dependable).** Set FluidTV as the home activity and turn off the stock launcher:

  ```bash
  adb shell cmd package set-home-activity io.github.lin8x.fluidtv/io.github.lin8x.fluidtv.MainActivity
  ```

  ```bash
  adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
  ```

  To undo it:

  ```bash
  adb shell pm enable com.google.android.apps.tv.launcherx
  ```

For a debug build, use the package name `io.github.lin8x.fluidtv.debug`.

## Permissions some TVs hide

Some boxes hide the screens for Usage access, Notification access, All files access or
Accessibility. FluidTV shows the matching command when it needs one:

```bash
adb shell appops set io.github.lin8x.fluidtv GET_USAGE_STATS allow
```

```bash
adb shell cmd notification allow_listener io.github.lin8x.fluidtv/io.github.lin8x.fluidtv.service.NotifListener
```

```bash
adb shell appops set io.github.lin8x.fluidtv MANAGE_EXTERNAL_STORAGE allow
```

```bash
adb shell settings put secure enabled_accessibility_services io.github.lin8x.fluidtv/io.github.lin8x.fluidtv.service.HomeService
```

## Uninstalling

Make a backup first if you want to keep your settings (**Settings › System › Backup and server ›
Back up now**). If you used the ADB Home method, turn the stock launcher back on (above). Then
uninstall FluidTV like any app (**Settings › Apps › FluidTV › Uninstall**), or:

```bash
adb uninstall io.github.lin8x.fluidtv
```
