# Home service (bridge)

A small private service for hserver. It keeps your Playnite PC game list for the handheld, collects stream stats, and can offer a fixed wake endpoint for one UpSnap device. It runs no shell commands, mounts no Docker socket and never lets a caller choose a target. Node 22+, no npm dependencies. App updates don't use it: they come from GitHub releases ([Updates](../docs/UPDATES.md)).

## Install or update

From the repository on your PC:

```sh
scp -r bridge hserver:pockethub-bridge
ssh -t hserver bash pockethub-bridge/install.sh
```

`install.sh` keeps the existing `.env` and data in `~/pockethub-updater`, creates any missing tokens, rebuilds the container and prints the handheld's read token and the gaming PC's library token. It binds to `100.96.25.125`; set `POCKET_BIND_IP` to use another LAN or Tailscale address. Never use `0.0.0.0` or a public address, and don't add port forwarding, a public reverse proxy or Tailscale Funnel.

For bridge wake, add `WAKE_ENABLED=true`, a separate `WAKE_TOKEN`, your `UPSNAP_URL`, the PC's `UPSNAP_DEVICE_ID`, an ordinary UpSnap user's identity and password, and the `UPSNAP_VERSION` you run to `.env` (see `.env.example`), then run `install.sh` again.

The container runs as a non-root user with a read-only filesystem apart from `/data` and a small temporary folder.

## Handheld setup

In PocketHub Stream, open **Settings > Advanced > Home server** and enter `http://SERVER-ADDRESS:8092` with the **read token**. For bridge wake, set Wake service to **Private bridge** in **PC & network addresses** and enter the same URL with the **wake token**.

## Endpoints

| Route | Authorization | Effect |
| --- | --- | --- |
| `GET /health` | None, private binding | Liveness only |
| `POST /v1/wake` | Wake token | One configured UpSnap device; empty body only |
| `GET /v1/library` | Read token | Playnite game list synced from the PC; ETag / If-None-Match |
| `GET /v1/library/images/SHA256` | Read token | One artwork file, named by its SHA-256 |
| `POST /v1/library/missing` | Library token | Which of the listed artwork hashes the server lacks |
| `PUT /v1/library/images/SHA256` | Library token | PNG, JPEG or WebP up to 3 MiB; must match its hash |
| `PUT /v1/library` | Library token | Replace the game list (schema 1, up to 5000 games); unused artwork is removed |
| `POST /v1/stream-stats` | Read token | Append one finished stream's stats |
| `GET /v1/stream-stats?limit=500` | Read token | Read recent stream stats back |

Wake has a 15-second cooldown and does not retry. An accepted wake does not mean Apollo is ready; the handheld polls Apollo itself.

Tokens over plain HTTP rely on the private network; over Tailscale the traffic is in its encrypted tunnel.

## Stream stats

The handheld sends one record per finished stream: game, resolution, frame rate, bitrate, codec, Home or Remote route, round-trip and end-to-end latency, decode time, host latency, frames lost on the network and dropped by the decoder, duration and how it ended. Unsent sessions wait for the next time the app opens with hserver reachable. Records go to `data/stream-stats/sessions.jsonl` (capped at 20 MB; move the file aside to start a new one).

## Tests

`node --test bridge/test/*.test.mjs` exercises the handlers without sockets or real wake requests. Set `POCKET_TEST_HTTP=true` to also test over real HTTP.
