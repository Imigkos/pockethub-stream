# PocketHub update service

A small private service for your home server. It stores the latest PocketHub APK for in-app updates, can pull new builds from GitHub Actions automatically, and can optionally offer a fixed wake endpoint for one UpSnap device. It runs no shell commands, mounts no Docker socket, scans nothing and never lets a caller choose a target. Node 22+, no npm dependencies. See [updates](../docs/UPDATES.md) for how the handheld uses it.

## Deploy

On the server, from a copy of this `bridge` folder:

```sh
cp .env.example .env
chmod 600 .env
openssl rand -hex 32   # run once per token
```

Edit `.env`:

- `POCKET_BIND_IP`: the server's LAN or Tailscale address. The service refuses to start without one. Never use `0.0.0.0` or a public address, and don't add port forwarding, a public reverse proxy or Tailscale Funnel.
- `READ_TOKEN`, `PUBLISH_TOKEN`, `WAKE_TOKEN`: three separately generated tokens. Keep them out of chat and source control.
- `LIBRARY_TOKEN`, optional: a fourth token for the gaming PC's Playnite add-on, which pushes your game list here. Leave it blank to turn library sync off. See [Playnite library](../docs/PLAYNITE.md).
- For automatic publishing, set `AUTO_PUBLISH_ENABLED=true`, `GITHUB_REPOSITORY` and a fine-grained `GITHUB_READ_TOKEN` limited to that repository with Actions read-only access.
- For bridge wake, set `WAKE_ENABLED=true`, your `UPSNAP_URL`, the PC's `UPSNAP_DEVICE_ID`, an ordinary UpSnap user's identity and password, and the `UPSNAP_VERSION` you run. Leave `WAKE_ENABLED=false` if you only want updates.

Then start it:

```sh
mkdir -p data
sudo chown 1000:1000 data
docker compose up -d --build
docker compose logs --tail=30
```

The container runs as a non-root user with a read-only filesystem apart from `/data` and a small temporary folder. It calls your existing UpSnap for wake and doesn't change it.

## Handheld setup

In PocketHub, open **Settings > Advanced > Update service** and enter `http://SERVER-ADDRESS:8092` with the **read token**. For bridge wake, open **Settings > Advanced > PC & network addresses**, set Wake service to **Private bridge**, and enter the same URL with the **wake token**. The publish token and GitHub token never go on the handheld.

To publish a build by hand, run `scripts/Publish-Update.ps1` with the APK, its version code and name, and `-Url http://SERVER-ADDRESS:8092`. It prompts for the publish token. Keep the same signing key and always increase the version code.

## Endpoints

| Route | Authorization | Effect |
| --- | --- | --- |
| `GET /health` | None, private binding | Minimal service liveness only |
| `GET /v1/update` | Read token | Latest version/hash/size manifest |
| `GET /v1/apk/latest.apk` | Read token | Immutable APK snapshot; optional If-Match hash |
| `PUT /v1/apk` | Publish token | Raw APK body; X-Version-Code / X-Version-Name headers |
| `POST /v1/wake` | Wake token | One configured UpSnap device; empty body only |
| `GET /v1/library` | Read token | Playnite game list synced from the PC; ETag / If-None-Match |
| `GET /v1/library/images/SHA256` | Read token | One artwork file, named by its SHA-256 |
| `POST /v1/library/missing` | Library token | Which of the listed artwork hashes the server lacks |
| `PUT /v1/library/images/SHA256` | Library token | PNG, JPEG or WebP up to 3 MiB; must match its hash |
| `PUT /v1/library` | Library token | Replace the game list (schema 1, up to 5000 games); unused artwork is removed |

Uploads are capped at 150 MiB, must have ZIP/APK magic bytes, and must increase the version code. They are staged and atomically published. The phone validates the actual APK identity, version and signing certificate before offering installation. A newer release replacing the advertised hash causes HTTP 412 and requires a fresh check. Old release files remain in `/data/releases`; retain or remove older files deliberately, outside active downloads.

Wake has a 15-second cooldown and does not retry automatically. An accepted wake does not mean Apollo is ready. PocketHub polls the actual streaming endpoint from the handheld. Cancel cannot undo a wake already accepted by UpSnap.

Token authentication over plain HTTP relies on the private network; over Tailscale traffic is carried in its encrypted tunnel. If exposing this on another private network that needs transport encryption, use a properly trusted HTTPS endpoint. TLS verification is never disabled.

## Tests and removal

`node --test bridge/test/*.test.mjs` exercises the production handler without sockets or real wake requests. To additionally test real HTTP on an unrestricted machine, set `POCKET_TEST_HTTP=true` first. Live UpSnap compatibility and phone installer behaviour need their own tests.

To stop the optional service later: `docker compose down` from this directory. This retains `.env` and `/data`, and does not affect the existing UpSnap service.

## Stream stats

PocketHub Stream sends one record per finished stream to `POST /v1/stream-stats`, using the update read token: game, resolution, frame rate, bitrate, codec, Home or Remote route, round-trip and end-to-end latency, decode time, host latency, frames lost on the network and dropped by the decoder, duration and how it ended. The handheld keeps unsent sessions and sends them the next time PocketHub opens with hserver reachable.

Records are appended to `data/stream-stats/sessions.jsonl` (capped at 20 MB; move the file aside to start a new one). Read them back with `GET /v1/stream-stats?limit=500` and the read token. No new settings are needed: rebuild and restart the container.
