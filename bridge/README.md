# Home service (bridge)

A small private service for hserver. It collects stream stats and can offer a fixed wake endpoint for one UpSnap device. It can also pass PocketHub PC updates through from GitHub. It runs no shell commands, mounts no Docker socket and never lets a caller choose a target. Node 22+, no npm dependencies. App updates don't use it: they come from GitHub releases ([Updates](../docs/UPDATES.md)).

## Install or update

From the repository on your PC:

```sh
scp -r bridge hserver:pockethub-bridge
ssh -t hserver bash pockethub-bridge/install.sh
```

`install.sh` keeps the existing `.env` and data in `~/pockethub-updater`, creates any missing tokens, rebuilds the container and prints the handheld's read token. It also removes the old Playnite library sync (its token and saved list). It binds to `100.96.25.125`; set `POCKET_BIND_IP` to use another LAN or Tailscale address. Never use `0.0.0.0` or a public address, and don't add port forwarding, a public reverse proxy or Tailscale Funnel.

For bridge wake, add `WAKE_ENABLED=true`, a separate `WAKE_TOKEN`, your `UPSNAP_URL`, the PC's `UPSNAP_DEVICE_ID`, an ordinary UpSnap user's identity and password, and the `UPSNAP_VERSION` you run to `.env` (see `.env.example`), then run `install.sh` again.

The container runs as a non-root user with a read-only filesystem apart from `/data` and a small temporary folder.

## Handheld setup

In PocketHub Stream, open **Settings > Advanced > Home server** and enter `http://SERVER-ADDRESS:8092` with the **read token**. For bridge wake, set Wake service to **Private bridge** in **PC & network addresses** and enter the same URL with the **wake token**.

## Endpoints

| Route | Authorization | Effect |
| --- | --- | --- |
| `GET /health` | None, private binding | Liveness only |
| `POST /v1/wake` | Wake token | One configured UpSnap device; empty body only |
| `POST /v1/stream-stats` | Read token | Append one finished stream's stats |
| `GET /v1/stream-stats?limit=500` | Read token | Read recent stream stats back |
| `GET /v1/pc-update/latest` | Read token | Newest PocketHub PC release: version, size, SHA-256, notes |
| `GET /v1/pc-update/download` | Read token | The newest `PocketHubPc.exe`, passed through from GitHub |

Wake has a 15-second cooldown and does not retry. An accepted wake does not mean Apollo is ready; the handheld polls Apollo itself.

Tokens over plain HTTP rely on the private network; over Tailscale the traffic is in its encrypted tunnel.

## PocketHub PC updates

The PocketHub PC repository is private, so the PC app checks for updates here and hserver fetches them from GitHub. To turn it on:

1. On GitHub, create a fine-grained personal access token: **Settings > Developer settings > Fine-grained tokens > Generate new token**. Repository access: **Only select repositories**, `pockethub-pc`. Permissions: **Contents: Read-only**. Nothing else.
2. On hserver, add it to `~/pockethub-updater/.env` as `PC_UPDATE_GITHUB_TOKEN=github_pat_...`, then run `install.sh` again.
3. In PocketHub PC, open **Updates** and enter `http://SERVER-ADDRESS:8092` with the **read token**.

The token never leaves hserver; it goes only to `api.github.com`, and downloads follow GitHub's redirect only to GitHub's own download hosts. Only `PC_UPDATE_REPO` (default `Imigkos/pockethub-pc`) is read. A release must carry `PocketHubPc.exe` and a `release.json` whose size matches; the PC app checks the SHA-256 before it replaces itself. The release answer is cached for 10 minutes.

## Stream stats

The handheld sends one record per finished stream: game, resolution, frame rate, bitrate, codec, Home or Remote route, round-trip and end-to-end latency, decode time, host latency, frames lost on the network and dropped by the decoder, duration and how it ended. Unsent sessions wait for the next time the app opens with hserver reachable. Records go to `data/stream-stats/sessions.jsonl` (capped at 20 MB; move the file aside to start a new one).

## Tests

`node --test bridge/test/*.test.mjs` exercises the handlers without sockets or real wake requests. Set `POCKET_TEST_HTTP=true` to also test over real HTTP.
