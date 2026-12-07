# Backups and sync

Everything here lives in **Settings › System › Backup and server** and **TVs and sync**.

## What a backup is

One `.fluidbak` file with the whole FluidTV state (profiles, profile pictures, home screen, looks,
settings, browser bookmarks) compressed with zstd and encrypted on the TV before it leaves it, with
the encryption you chose ([encryption.md](encryption.md)). Your apps and their data aren't in it;
Android keeps those.

- **How often:** every change, every 15 minutes, every hour, every 6 hours, daily, weekly, or off. A
  scheduled backup is skipped when nothing changed since the last one. **Back up now** sends one straight away.
- **Keep:** the last 5, the last 30, or forever. Older ones are deleted from each place.
- **Compression:** maximum (smallest), balanced or fast.
- **Save a backup file to Files** writes one into `Download/FluidTV` so you can copy it anywhere.

## Backup places

Add as many as you like and turn each on or off. Every place has **Test connection**, which signs in and lists
the folder (or checks it is writable) without sending a backup.

| Place | Notes |
| --- | --- |
| Your FluidTV server | The [Docker companion](self-hosting.md). Also carries sync. |
| A folder on this TV | `Download/FluidTV/Backups`. Lost if the TV is reset; pair it with another place. |
| USB drive | Any drive Android can mount. |
| SFTP | Password or key. |
| FTP and FTPS | FTPS explicit (port 21) or implicit (990). Plain FTP sends the login unencrypted; the backup itself is still encrypted. |
| WebDAV and Nextcloud | Any WebDAV server. |
| SMB | Windows shares and most NAS boxes. |
| S3-compatible | Backblaze B2, Wasabi, MinIO, AWS and others. |
| Google Drive | See below. |

### Google Drive without Google Play Services

FluidTV contains no Google library and makes no call to Google until you add a Drive place.

1. In the [Google Cloud console](https://console.cloud.google.com/), create a project, enable the
   **Google Drive API**, and create an OAuth client of type **TVs and Limited Input devices**.
2. In FluidTV, add a **Google Drive** place and type the client ID and client secret.
3. Choose **Sign in with Google**. FluidTV shows a short code and a QR; open the link on your phone,
   type the code and allow access.

FluidTV asks only for `drive.file`, so it can see and change only the files it made. It talks to
Google's device sign-in and the Drive REST API over plain HTTPS. To stop, remove the place in
FluidTV and the app in your Google account's security settings.

## Restoring

**Restore from a file…** or **Restore an earlier version** (from any place). On a new TV, the
first-run setup offers **Copy from my other TV**, which joins your sync group; to restore a backup
instead, finish or skip setup and use **Backup and server › Restore from a file…**. To open a backup
you need one of:

- this TV's key (same TV, nothing reset);
- your **recovery key**, 32 words shown in **Settings › Privacy and security › Encryption › Show
  recovery key** after your PIN. Write it down;
- your PIN, if **Protect backups with my PIN** is on (it turns on when you set a PIN).

Backups made with any encryption setting, and by older FluidTV versions, open in newer ones.

## Sync between TVs

All your TVs share one sync group and one group key.

- **Add another TV:** **TVs and sync › Add another TV** shows six words. Type them on the new TV
  during setup; it receives the group key and copies everything. With **Strong** encryption the
  key travels through a hybrid X25519 + ML-KEM-768 exchange.
- **How changes travel:** through your server, or a backup place such as a NAS, or both. A TV that
  was offline catches up when it's back.
- **How often to sync:** Live (about 1 second: your changes go out at once, and other TVs' arrive
  through one long-polling request the server holds open, so nothing polls), every 10 seconds,
  every minute, 5, 15 or 30 minutes, every hour, once a day, or only when you press Sync now. Without
  a server the fastest is every minute. After a failure it waits 2 s, 4 s, 8 s… up to a minute.
- **What syncs:** everything, or what you choose. Each TV keeps its own Wi-Fi and VPN, Home button
  method, storage folders and name.
- **Conflicts:** changes to different things always merge. When two TVs change the same thing
  before they sync, the newest change wins (or "this TV wins"), and the other version stays in
  **Sync history**, where you can undo it.

Sync changes are encrypted on the TV like backups; the server and backup places only ever hold
ciphertext.
