# Optional private hserver service

This service provides private APK distribution and, optionally, a fixed-target UpSnap wake endpoint. It has no shell/command execution, Docker socket mount, LAN scan or caller-selected device. Node 22+, no npm dependencies.

**Not deployed. Get the user's approval before changing hserver.** Its known Tailscale address is `100.96.25.125`; existing UpSnap is on `8091`. This new service uses `8092` only after a deliberate deployment.

## Review before deployment

1. On hserver, inspect the existing UpSnap container without modifying it:

```sh
docker ps --filter name=upsnap --format '{{.Names}} {{.Image}}'
docker inspect upsnap --format '{{.Config.Image}} {{.Image}}'
docker inspect upsnap --format '{{json .Config.Labels}}'
```

Use the real container name if different. Record the image tag, digest and any version label. For a `latest` tag, also check the UpSnap UI/release information; the tag alone does not establish a version. Do not upgrade/reconfigure it automatically. Check that the installed version supports the upstream routes and `async=true` documented in `docs/INTEGRATIONS.md`.

2. Review this service's source and Compose configuration. The port binding requires an explicit **private** address. Keep it private over LAN/Tailscale; do not set up public reverse proxies, port forwarding or Tailscale Funnel.
3. Create a separate ordinary UpSnap user if using the optional wake integration. Pocket Hub does not need superuser credentials. Confirm the actual Apollo device record ID from the running UpSnap installation.

## Deployment commands (run only after approval)

From a reviewed copy of this `bridge` directory on hserver:

```sh
cp .env.example .env
chmod 600 .env
openssl rand -hex 32
openssl rand -hex 32
openssl rand -hex 32
```

Edit `.env`: set `POCKET_BIND_IP=100.96.25.125` (or your chosen private LAN address), paste three independently generated tokens into READ_TOKEN, PUBLISH_TOKEN and WAKE_TOKEN. Do not paste credentials into chat or source control. For updates alone leave `WAKE_ENABLED=false`; UpSnap credentials are then unnecessary.

For wake support, set `WAKE_ENABLED=true`, the existing `UPSNAP_URL`, its actual `UPSNAP_DEVICE_ID`, ordinary-user identity/password and the observed `UPSNAP_VERSION`. The version is recorded configuration, not an automatically detected claim.

```sh
mkdir -p data
sudo chown 1000:1000 data
docker compose up -d --build
docker compose logs --tail=30
```

The non-root container has a read-only filesystem except `/data` and a small temporary directory. No host networking is needed because it calls existing UpSnap; UpSnap remains responsible for Wake-on-LAN. Only this service is created. Existing UpSnap/Apollo containers/configuration remain untouched.

## Phone setup and publishing

In Pocket Hub Settings, set update URL `http://100.96.25.125:8092` and enter **READ_TOKEN**. For optional bridge wake, select Private bridge, set the same base URL and enter **WAKE_TOKEN**. Save. Publish new versions from Windows:

```powershell
.\scripts\Build.ps1 -VersionCode 2 -VersionName 0.1.1 -Publish -UpdateUrl http://100.96.25.125:8092
```

The Windows script prompts for **PUBLISH_TOKEN**. The phone must never receive this token. On the phone use Check for updates → Download → Install. Keep the same signing key as the first installed APK and always increase the version code. Updates preserve app data; uninstalling does not.

## Endpoints

| Route | Authorization | Effect |
| --- | --- | --- |
| `GET /health` | None, private binding | Minimal service liveness only |
| `GET /v1/update` | Read token | Latest version/hash/size manifest |
| `GET /v1/apk/latest.apk` | Read token | Immutable APK snapshot; optional If-Match hash |
| `PUT /v1/apk` | Publish token | Raw APK body; X-Version-Code / X-Version-Name headers |
| `POST /v1/wake` | Wake token | One configured UpSnap device; empty body only |

Uploads are capped at 150 MiB, must have ZIP/APK magic bytes, and must increase the version code. They are staged and atomically published. The phone validates the actual APK identity, version and signing certificate before offering installation. A newer release replacing the advertised hash causes HTTP 412 and requires a fresh check. Old release files remain in `/data/releases`; retain or remove older files deliberately, outside active downloads.

Wake has a 15-second cooldown and does not retry automatically. An accepted wake does not mean Apollo is ready. Pocket Hub polls the actual streaming endpoint from the handheld. Cancel cannot undo a wake already accepted by UpSnap.

Token authentication over plain HTTP relies on the private network; over Tailscale traffic is carried in its encrypted tunnel. If exposing this on another private network that needs transport encryption, use a properly trusted HTTPS endpoint. TLS verification is never disabled.

## Tests and removal

`node --test bridge/test/*.test.mjs` exercises the production handler without sockets or real wake requests. To additionally test real HTTP on an unrestricted machine, set `POCKET_TEST_HTTP=true` first. Live UpSnap compatibility and phone installer behaviour need their own tests.

To stop the optional service later: `docker compose down` from this directory. This retains `.env` and `/data`, and does not affect the existing UpSnap service.
