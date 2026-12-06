# Running the FluidTV server

The server is optional. It's a small Go program that:

- stores your TVs' encrypted backups,
- passes encrypted sync changes between your TVs in about a second,
- hands a new TV its one-time join ticket,
- shares a folder with your PC (files in `to-tv` show up on your TVs; files they send land in
  `from-tv`),
- can fetch weather and the update list for your TVs, so they don't contact the internet
  themselves.

It never sees anything unencrypted. The image is
[`ghcr.io/lin8x/fluidtv-launcher`](https://github.com/Lin8x/FluidTV-Launcher/pkgs/container/fluidtv-launcher)
for amd64 and arm64 (a Raspberry Pi 4 or newer is plenty), about 5 MB, distroless, running as a
non-root user, and signed with cosign ([verify.md](verify.md)).

## Docker Compose

Save this as `compose.yaml` (it's the same as
[`server/docker-compose.yml`](../server/docker-compose.yml)):

```yaml
services:
  fluidtv:
    image: ghcr.io/lin8x/fluidtv-launcher:latest
    container_name: fluidtv-server
    restart: unless-stopped
    # Host networking lets TVs find the server by themselves (mDNS). Without it, remove this
    # line, uncomment "ports", and type the server's address on the TV instead.
    network_mode: host
    # ports:
    #   - "8686:8686"
    environment:
      FLUIDTV_NAME: "FluidTV server"
      # FLUIDTV_CODE: "123456"   # fix the server code; otherwise one is made and printed in the log
    volumes:
      - fluidtv-data:/data
      # Share a folder with your PC (give it to the server's user first: sudo chown -R 65532 <folder>)
      # - /path/on/your/pc/FluidTV:/data/shared

volumes:
  fluidtv-data:
```

```bash
docker compose up -d
```

```bash
docker compose logs fluidtv
```

The log shows the **server code**. The first TV connects without it; later TVs ask for it. In
FluidTV: **Settings › System › Backup and server › Your FluidTV server › Find it on my network**.

The dashboard at `http://<server>:8686/` asks for the code once, then lists your TVs and backups
and lets you send files to your TVs.

## docker run

```bash
docker run -d --name fluidtv-server --restart unless-stopped --network host -v fluidtv-data:/data ghcr.io/lin8x/fluidtv-launcher:latest
```

Without host networking (no automatic discovery; type the address on the TV):

```bash
docker run -d --name fluidtv-server --restart unless-stopped -p 8686:8686 -v fluidtv-data:/data ghcr.io/lin8x/fluidtv-launcher:latest
```

## Portainer

**Stacks › Add stack › Web editor**, paste the compose file above, and **Deploy the stack**. The
server code is in the container's logs.

## Without Docker

Each release has static binaries for Linux:
[`fluidtv-server-linux-amd64`](https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/fluidtv-server-linux-amd64)
and
[`fluidtv-server-linux-arm64`](https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/fluidtv-server-linux-arm64).

```bash
chmod +x fluidtv-server-linux-amd64 && FLUIDTV_DATA=$HOME/fluidtv-data ./fluidtv-server-linux-amd64
```

## Settings

| Variable | Default | What it does |
| --- | --- | --- |
| `FLUIDTV_PORT` | `8686` | Port to listen on |
| `FLUIDTV_DATA` | `/data` | Where backups, sync logs and the server code live |
| `FLUIDTV_NAME` | `FluidTV server` | The name TVs show |
| `FLUIDTV_CODE` | random, saved in `code` | The code new TVs and the dashboard need |
| `FLUIDTV_MDNS` | on | `0` stops announcing `_fluidtv._tcp` on the network |

## Health check

The image has a Docker `HEALTHCHECK` (`fluidtv-server health`, every 30 seconds), so
`docker ps` shows `healthy`. For other monitors (Uptime Kuma and the like), use
`GET http://<server>:8686/api/ping`, which answers `200` with the server version.

## Updates and backups of the server

```bash
docker compose pull && docker compose up -d
```

Everything the server keeps is in the `fluidtv-data` volume. The backups in it are already
encrypted; to keep a copy elsewhere, back up the volume with your usual tools.

## API

`/api/ping`, `/api/register`, `/api/backups[/name]`, `/api/sync/{group}/{tv|tvs|log}`,
`/api/join/{ticket}`, `/api/files[/raw]`, `/api/weather[/geo]`, `/api/update/releases`,
`/api/crash`. Backups, sync, files and crash reports need the token a TV gets when it registers
with the server code. `/api/ping`, registration, weather and the update list are open; a join
ticket is a one-time random ID that expires after 10 minutes, and its contents are encrypted.

## Security

- Keep it on your home network. It speaks plain HTTP; everything it stores is encrypted by your
  TVs, but the server code and tokens travel in the clear. To reach it from outside, put it behind
  a VPN (WireGuard, Tailscale) rather than opening a port.
- Report problems as described in [SECURITY.md](../SECURITY.md).
