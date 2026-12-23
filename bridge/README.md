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
| `GET /v1/speedtest?mb=16` | Read token | 1–64 MiB of filler, so the handheld can time its download from home (bitrate recommendation) |
| `GET /v1/themes` | Read token | The theme store: image themes in `data/themes` |
| `GET /v1/themes/<ID>/preview.jpg` or `backdrop.jpg` | Read token | A theme's thumbnail or full picture |

Wake has a 15-second cooldown and does not retry. An accepted wake does not mean Apollo is ready; the handheld polls Apollo itself.

Tokens over plain HTTP rely on the private network; over Tailscale the traffic is in its encrypted tunnel.

## PocketHub PC updates

PocketHub PC checks for updates here, and hserver reads the newest release of `Imigkos/pockethub-pc` from GitHub. The repository is public, so this works with no setup beyond running `install.sh` with this version. In PocketHub PC, open **Updates** and enter `http://SERVER-ADDRESS:8092` with the **read token**.

`PC_UPDATE_GITHUB_TOKEN` is optional: set a fine-grained, read-only *Contents* token for the repository only if it becomes private again, or if GitHub's limit for anonymous requests (60 an hour per address) is ever reached. Answers are cached for 10 minutes, so normal use stays far below it.

GitHub is reached only at `api.github.com`, and downloads follow its redirect only to GitHub's own download hosts. Only `PC_UPDATE_REPO` (default `Imigkos/pockethub-pc`) is read. A release must carry `PocketHubPc.exe` and a `release.json` whose size matches; the PC app checks the SHA-256 before it replaces itself.

## Theme store

Image themes (Settings > Appearance > Choose theme) keep their pictures here, not in the app or the repository. Each theme is a folder `~/pockethub-updater/data/themes/<ID>/` with:

- `theme.json`: `{ "name": "Night City", "tagline": "…", "game": "…", "version": 1, "order": 20 }`
- `preview.jpg`: a thumbnail, about 640 px wide
- `backdrop.jpg`: the full picture, up to 1920 px (12 MB at most)

`<ID>` is the app's theme name, such as `NIGHT_CITY`; the app needs a version that knows the theme's look. Raise `version` after replacing a picture so handhelds download it again. To add or update themes, copy the folders in and make them readable by the container (uid 1000); no restart is needed:

```sh
scp pockethub-themes.tar.gz hserver:
ssh hserver 'mkdir -p ~/pockethub-updater/data/themes && tar -xzf pockethub-themes.tar.gz -C ~/pockethub-updater/data/themes && sudo chown -R 1000:1000 ~/pockethub-updater/data/themes'
```

## Stream stats

The handheld sends one record per finished stream: game, resolution, frame rate, bitrate, codec, Home or Remote route, round-trip and end-to-end latency, decode time, host latency, frames lost on the network and dropped by the decoder, duration and how it ended. Unsent sessions wait for the next time the app opens with hserver reachable. Records go to `data/stream-stats/sessions.jsonl` (capped at 20 MB; move the file aside to start a new one).

## Tests

`node --test bridge/test/*.test.mjs` exercises the handlers without sockets or real wake requests. Set `POCKET_TEST_HTTP=true` to also test over real HTTP.
