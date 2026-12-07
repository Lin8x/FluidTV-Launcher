# Running the FluidTV server

**Port 8686.** HTTPS and HTTP on the same port. That's the only port, unless you want automatic
discovery from a Docker bridge network (then also 5353/udp).

## In three commands

Docker on Linux (a Raspberry Pi 4 or newer is plenty):

```bash
docker run -d --name fluidtv --restart unless-stopped --network host -v fluidtv:/data ghcr.io/lin8x/fluidtv-launcher
```

```bash
docker logs fluidtv
```

The log's first lines say where it is and how to link:

```
FluidTV server listening on https://192.168.1.20:8686 · pair code 381466
```

Then on the TV: **Settings › Devices and linking › Link a device**. It finds the server by itself;
check the 6-digit match code is the same on both screens. To see it again later:

```bash
docker exec fluidtv fluidtv-server status
```

Without Docker, on Linux or macOS:

```bash
curl -fsSL https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/install.sh | sh -s -- --server
```

```bash
sudo fluidtv-server status --data /var/lib/fluidtv
```

(On a Mac it's just `fluidtv-server status`.) On Windows, unzip `FluidTV-Server-Windows-amd64.zip`,
open an administrator terminal in that folder, and run `.\fluidtv-server.exe install`, then
`.\fluidtv-server.exe status --data "C:\ProgramData\FluidTV"`.

## What it does

The server is optional; FluidTV works fully without one. With one:

- your TVs' encrypted backups are kept there,
- your TVs sync live (about a second) instead of through a backup place,
- your phone and PCs stay linked even while the TV is off,
- a shared folder moves files between your PC and your TVs,
- it can fetch weather and update lists, so your TVs don't contact the internet for them.

It never sees anything unencrypted: backups and sync changes are encrypted on the TV first
([encryption.md](encryption.md)). It has no screen of its own; everything is in its log,
`fluidtv-server status`, and FluidTV's settings.

## Every way to run it

| Where | How |
| --- | --- |
| Docker | `docker run` above, or [`server/compose.yaml`](../server/compose.yaml): `docker compose up -d` |
| Portainer | **Stacks › Add stack › Web editor**, paste [`deploy/portainer-stack.yml`](../deploy/portainer-stack.yml) |
| Unraid | [`deploy/unraid/fluidtv-server.xml`](../deploy/unraid/fluidtv-server.xml) in **Docker › Add Container** |
| TrueNAS SCALE | **Apps › Install via YAML** with [`deploy/truenas/compose.yaml`](../deploy/truenas/compose.yaml) |
| CasaOS | **Custom Install › Import** [`deploy/casaos/docker-compose.yml`](../deploy/casaos/docker-compose.yml) |
| Linux | `install.sh --server` (above), or the `.deb` / `.rpm`, or the `.tar.gz` and `sudo ./fluidtv-server install` |
| macOS | `install.sh --server`, or the `.tar.gz` and `./fluidtv-server install` (launchd, starts with your Mac) |
| Windows | the `.zip`, then `fluidtv-server.exe install` from an administrator terminal (a Windows service, with a firewall rule for 8686) |

Release files (always the newest at `…/releases/latest/download/<name>`):
`FluidTV-Server-Linux-{amd64,arm64}.tar.gz`, `.deb`, `.rpm`, `FluidTV-Server-macOS-{amd64,arm64}.tar.gz`,
`FluidTV-Server-Windows-amd64.zip`, and the image `ghcr.io/lin8x/fluidtv-launcher` (amd64 and arm64,
distroless, non-root, cosign-signed). Check any of them with [verify.md](verify.md).

### Docker networking

Host networking (`--network host`, Linux only) is easiest: TVs find the server by themselves and
the pairing address is your computer's. With the default bridge network, publish the ports and
tell the server your computer's address, or it can only offer Docker's internal one:

```bash
docker run -d --name fluidtv --restart unless-stopped -p 8686:8686 -p 5353:5353/udp -e FLUIDTV_PUBLIC=192.168.1.20 -v fluidtv:/data ghcr.io/lin8x/fluidtv-launcher
```

The server warns in its log when it only sees Docker's internal address.

## Commands

```
fluidtv-server [serve] [flags]   run it (what Docker and the services do)
fluidtv-server status            address, port, certificate, linked devices, storage
fluidtv-server pair              a one-time code and a QR code to link a TV, phone or PC
fluidtv-server files             list, get, put or rm files in the shared folder
fluidtv-server install           run it as a service (systemd, launchd or Windows)
fluidtv-server uninstall         remove that service (your data stays)
fluidtv-server update            download, verify and install the newest release
fluidtv-server health            exit 0 if the server here answers (Docker's health check uses it)
fluidtv-server version
```

`status` and `pair` talk to the server running on the same computer, with a key from its data
folder, so run them as the same user (with `sudo` and `--data /var/lib/fluidtv` for the Linux
service, or `docker exec fluidtv …` for Docker).

`update` downloads the release for your computer, checks `SHA256SUMS` against the FluidTV release
key built into the program, checks the download against it, and swaps the program in place. Then
restart the service. Docker: `docker pull ghcr.io/lin8x/fluidtv-launcher` and recreate the container.

## Settings

Lowest to highest priority: built-in defaults, the config file `<data>/fluidtv-server.json` (or
`--config FILE`), `FLUIDTV_*` environment variables, then flags.

| Flag | Variable | Default | What it does |
| --- | --- | --- | --- |
| `--port` | `FLUIDTV_PORT` | `8686` | The port, for HTTPS and HTTP |
| `--data` | `FLUIDTV_DATA` | `/data` in Docker, otherwise your config folder (`/var/lib/fluidtv` for the Linux service) | Everything it keeps |
| `--name` | `FLUIDTV_NAME` | `FluidTV server` | The name devices show |
| `--tls` | `FLUIDTV_TLS` | `auto` | `auto`: its own certificate, pinned by fingerprint; `off`: behind your reverse proxy; or `cert.pem,key.pem` |
| `--public` | `FLUIDTV_PUBLIC` | | Extra addresses for pairing: a VPN address (Tailscale, WireGuard) or a domain, comma separated |
| `--mdns` | `FLUIDTV_MDNS` | `on` | Announce `_fluidtv._tcp` on the network |
| `--metrics` | `FLUIDTV_METRICS` | off | Serve `/metrics` (Prometheus) |
| `--log` | `FLUIDTV_LOG` | `text` | `text` or `json` log lines on stdout |
| `--rate` | `FLUIDTV_RATE` | `30` | Tries per minute per address for codes and sign-in |
| `--key-file` | `FLUIDTV_KEY_FILE` | `<data>/keys/at-rest.key` | The key that encrypts the data folder (see [What's stored](#whats-stored)) |
| | `FLUIDTV_CODE` | random | Fixes the server code that TVs from before 0.2.4 use |

The config file is JSON with the same names: `{"port": 8686, "name": "Den server", "public": "100.64.0.5"}`.

## Linking devices

Each TV, phone and PC links once and gets its own long-lived key; you can remove any of them
(**Settings › Devices and linking › Linked devices**, or it stops working at once).

- **Find nearby:** the server announces `_fluidtv._tcp` with its version, name, addresses and
  certificate fingerprint (no codes or secrets).
- **QR code:** `fluidtv://pair?v=1&a=<address>&a=…&c=<code>&f=<fingerprint>&s=<secret>&n=<name>`.
  The code works once, for 10 minutes. `fluidtv-server pair` prints one in your terminal.
- **Type it in:** address, the one-time code, and optionally the fingerprint.
- **Check the code:** both screens show a 6-digit match code made from the certificate fingerprint
  each side sees and the pairing code (the server's log and `fluidtv-server pair` show it). If they
  match, nobody is in between.

Each device also keeps a signing key that never leaves it (on a TV, an ECDSA P-256 key in the
Android Keystore). The server stores the public half when it links. On connect the device signs a
one-time challenge and gets a 12-hour session, which every request carries next to its key, so a
copied key is useless without the device itself. Removing a device stops its key and its sessions
on its next request. TVs linked before 0.2.5 keep working and register their signing key the first
time they connect after updating.

Linked devices reconnect by themselves. Live sync is one quiet open connection (long-polling,
up to 55 seconds per request), not constant polling; changes made offline are queued and sent
when the connection is back.

## HTTPS

With `--tls auto` (the default) the server makes its own certificate once (ECDSA P-256, kept in
`<data>/tls/`) and serves TLS 1.3. Devices don't trust it through a certificate authority: they
pin its SHA-256 fingerprint when they link, so it never needs renewing. Plain HTTP stays on the
same port for TVs set up before 0.2.4 and for a reverse proxy; everything they send is end-to-end
encrypted anyway.

Behind a reverse proxy doing HTTPS with a real certificate, set `--tls off` and point the proxy at
port 8686:

Caddy (`Caddyfile`):

```
fluidtv.example.com {
	reverse_proxy 127.0.0.1:8686
}
```

nginx:

```nginx
server {
    listen 443 ssl;
    server_name fluidtv.example.com;
    ssl_certificate     /etc/letsencrypt/live/fluidtv.example.com/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/fluidtv.example.com/privkey.pem;
    ssl_protocols TLSv1.3;
    client_max_body_size 200m;
    location / {
        proxy_pass http://127.0.0.1:8686;
        proxy_read_timeout 70s;   # live sync holds requests up to 55 s
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    }
}
```

Traefik (labels on the container, with `FLUIDTV_TLS=off`):

```yaml
labels:
  - traefik.enable=true
  - traefik.http.routers.fluidtv.rule=Host(`fluidtv.example.com`)
  - traefik.http.routers.fluidtv.tls.certresolver=letsencrypt
  - traefik.http.services.fluidtv.loadbalancer.server.port=8686
```

Add the domain with `--public fluidtv.example.com` so pairing offers it. To reach the server from
outside your home, a VPN (Tailscale, WireGuard) is simpler and safer than opening a port.

## Health, logs and metrics

- `GET /healthz`: the process is up. `GET /readyz`: it can take work (data folder writable, not
  stopping). Docker's `HEALTHCHECK` runs `fluidtv-server health`, so `docker ps` shows `healthy`.
- Logs are structured lines on stdout (`--log json` for JSON): `docker logs fluidtv`,
  `journalctl -u fluidtv-server`, or `~/Library/Logs/fluidtv-server.log` on a Mac.
- `--metrics` adds `GET /metrics`: uptime, requests, linked devices, sync and backup writes, data size.
- On SIGTERM (`docker stop`, `systemctl stop`) it stops taking new requests, lets the ones in flight
  finish (up to 20 seconds), and exits. Every write goes to a temporary file that is synced to disk
  and then renamed, so a power cut leaves the old or the new version, never half of one.

## What's stored

Everything is in the data folder, readable only by the server's user:

| Path | What |
| --- | --- |
| `backups/` | Your TVs' `.fluidbak` files, end-to-end encrypted by the TVs |
| `sync/<group>/` | Sync changes (end-to-end encrypted) and the group's TV list, encrypted at rest |
| `tokens.json` | Linked devices: name, type, address, public keys and a hash of each one's key, encrypted at rest |
| `shared/to-tv`, `shared/from-tv` | The folder shared with your PC: names, dates and contents encrypted at rest |
| `crash/` | Crash reports your TVs sent, if you turned that on, encrypted at rest |
| `tls/` | The server's certificate and private key |
| `keys/` | The at-rest key (unless `--key-file` puts it elsewhere) and a check value |
| `code`, `admin.token` | The old server code, and the key `status` and `pair` use |

**Encrypted at rest:** what your TVs didn't already encrypt is encrypted by the server with
AES-256-GCM (the cipher of Standard backups), a new key per file derived with HKDF-SHA256 from a
32-byte master key, in 64 KiB chunks so changed or cut-off files don't open. Shared-folder file
names are replaced on disk by a keyed hash. Servers from before 0.2.5 encrypt their old plain files
once at start-up.

The master key is `keys/at-rest.key` by default. That protects a copy of the data folder only if
the key isn't copied with it, so for real protection keep it somewhere else and point
`--key-file` / `FLUIDTV_KEY_FILE` at it (a Docker secret, a systemd credential, a USB stick). Lose
the key and the encrypted files can't be opened; the server refuses to start with a wrong one.

Files you copy straight into `shared/to-tv` on the server's disk still work: the server encrypts
them and removes the plain copy the next time the folder is listed. To take files out on the
server itself: `fluidtv-server files get from-tv/<name> > <name>` (or `docker exec fluidtv …`).

## Security

- Keep it on your home network or behind a VPN. Codes and sign-in are rate limited (30 tries a
  minute per address), pairing codes work once for 10 minutes, device keys are stored only
  as hashes, and each device proves it holds its own signing key on connect.
- The image runs as a non-root user in a distroless image with no shell. The Linux service runs as
  its own `fluidtv` user with systemd's sandboxing (read-only system, no new privileges, no devices).
- Report problems as described in [SECURITY.md](../SECURITY.md).

## API

`/api/ping`, `/api/auth/challenge`, `/api/auth/session`, `/api/pair/start`, `/api/pair/claim`, `/api/devices[/<id>|/me]`, `/api/register`
(TVs from before 0.2.4), `/api/backups[/name]`, `/api/sync/<group>/{tv|tvs|log}` (`log?after=N&wait=S`
long-polls), `/api/join/<ticket>`, `/api/files[/raw]`, `/api/weather[/geo]`, `/api/update/releases`,
`/api/crash`, `/healthz`, `/readyz`, `/metrics`. Everything but ping, health, pairing and the old
registration needs a linked device's key, and for a device with a signing key, its session
(`X-FluidTV-Session`).
