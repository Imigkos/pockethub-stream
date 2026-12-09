#!/usr/bin/env bash
set -euo pipefail
umask 077

SOURCE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
DEST="$HOME/pockethub-updater"
PROJECT=pockethub-updater
BIND_IP=100.96.25.125

for tool in docker curl openssl ip sha256sum; do
    command -v "$tool" >/dev/null || { printf 'Missing required command: %s\n' "$tool" >&2; exit 1; }
done
docker info >/dev/null 2>&1 || { printf 'This SSH user needs Docker access. No deployment was performed.\n' >&2; exit 1; }
docker compose version >/dev/null
ip -o -4 addr show | awk '{sub(/\/.*/, "", $4); print $4}' | grep -Fxq "$BIND_IP" || {
    printf 'The expected hserver Tailscale IP %s is not active. Stop and check Tailscale.\n' "$BIND_IP" >&2; exit 1;
}

# Refuse a port already published by any other Compose project/container.
PORT_OWNERS="$(docker ps --filter publish=8092 --format '{{.Label "com.docker.compose.project"}}')"
if [[ -n "$PORT_OWNERS" ]] && printf '%s\n' "$PORT_OWNERS" | grep -vxq "$PROJECT"; then
    printf 'Port 8092 is already used by another service. Nothing was changed.\n' >&2; exit 1
fi
if [[ -z "$PORT_OWNERS" ]] && command -v ss >/dev/null && ss -H -ltn 'sport = :8092' | grep -q .; then
    printf 'Port 8092 is already in use. Nothing was changed.\n' >&2; exit 1
fi
[[ ! -L "$DEST" ]] || { printf 'Refusing a symlink deployment directory.\n' >&2; exit 1; }
mkdir -p "$DEST"
[[ ! -L "$DEST/.env" && ! -L "$DEST/data" ]] || { printf 'Refusing symlink environment/data paths.\n' >&2; exit 1; }
if [[ -e "$DEST/.env" ]]; then
    grep -Fxq "POCKET_BIND_IP=$BIND_IP" "$DEST/.env" && grep -Fxq 'WAKE_ENABLED=false' "$DEST/.env" || {
        printf 'Existing settings differ from this updates-only deployment. Stop and review them.\n' >&2; exit 1;
    }
else
    READ_TOKEN="$(openssl rand -hex 32)"
    PUBLISH_TOKEN="$(openssl rand -hex 32)"
    printf 'POCKET_BIND_IP=%s\nREAD_TOKEN=%s\nPUBLISH_TOKEN=%s\nWAKE_ENABLED=false\n' \
        "$BIND_IP" "$READ_TOKEN" "$PUBLISH_TOKEN" > "$DEST/.env"
    unset READ_TOKEN PUBLISH_TOKEN
fi
# The Playnite library sync has its own token, so the gaming PC never holds the publish token.
if ! grep -q '^LIBRARY_TOKEN=.\+' "$DEST/.env"; then
    env_next="$(mktemp "$DEST/.env.XXXXXX")"
    grep -v '^LIBRARY_TOKEN=' "$DEST/.env" > "$env_next" || true
    printf 'LIBRARY_TOKEN=%s\n' "$(openssl rand -hex 32)" >> "$env_next"
    mv -- "$env_next" "$DEST/.env"
fi
SHOW_LIBRARY_TOKEN=false
for argument in "$@"; do if [[ "$argument" == library ]]; then SHOW_LIBRARY_TOKEN=true; fi; done
chmod 600 "$DEST/.env"
if [[ "${1:-}" == auto || "${1:-}" == auto-refresh ]]; then
    source "$SOURCE/github-check.sh"
    GITHUB_READ_TOKEN="$(sed -n 's/^GITHUB_READ_TOKEN=//p' "$DEST/.env")"
    if [[ -z "$GITHUB_READ_TOKEN" || "${1:-}" == auto-refresh ]]; then
        printf '\nAutomatic updates need a fine-grained GitHub token restricted to Imigkos/pockethub, Actions: read-only.\n'
        read -r -s -p 'GitHub read-only token (hidden input): ' GITHUB_READ_TOKEN < /dev/tty
        printf '\n'
    fi
    [[ "$GITHUB_READ_TOKEN" =~ ^[A-Za-z0-9_]{20,}$ ]] || { printf 'Invalid GitHub token format. Existing update service was not changed.\n' >&2; exit 1; }
    check_github_read_token "$DEST" "$GITHUB_READ_TOKEN"
    env_next="$(mktemp "$DEST/.env.XXXXXX")"
    awk '!/^(AUTO_PUBLISH_ENABLED|GITHUB_READ_TOKEN|GITHUB_REPOSITORY|GITHUB_BRANCH|AUTO_PUBLISH_INTERVAL)=/' "$DEST/.env" > "$env_next"
    printf 'AUTO_PUBLISH_ENABLED=true\nGITHUB_REPOSITORY=Imigkos/pockethub\nGITHUB_BRANCH=main\nAUTO_PUBLISH_INTERVAL=120\nGITHUB_READ_TOKEN=%s\n' "$GITHUB_READ_TOKEN" >> "$env_next"
    mv -- "$env_next" "$DEST/.env"
    unset GITHUB_READ_TOKEN
fi
for file in server.mjs auto-publisher.mjs artifact.mjs library.mjs package.json Dockerfile compose.yaml; do
    [[ ! -L "$DEST/$file" ]] || { printf 'Refusing symlink service file: %s\n' "$file" >&2; exit 1; }
    cp -- "$SOURCE/$file" "$DEST/$file"
done
mkdir -p "$DEST/data"
if [[ "$(stat -c %u "$DEST/data")" != 1000 ]]; then
    printf 'Assigning this updater data directory to container user 1000.\n'
    sudo chown 1000:1000 "$DEST/data"
fi

cd "$DEST"
docker compose -p "$PROJECT" up -d --build
healthy=false
for attempt in {1..20}; do
    if curl --noproxy '*' -fsS --connect-timeout 2 --max-time 3 "http://$BIND_IP:8092/health" >/dev/null; then
        healthy=true; break
    fi
    sleep 1
done
[[ "$healthy" == true ]] || { printf 'Updater health check failed.\n' >&2; docker compose -p "$PROJECT" logs --tail=20; exit 1; }
unauthorized="$(curl --noproxy '*' -sS -o /dev/null -w '%{http_code}' --max-time 5 "http://$BIND_IP:8092/v1/update")"
[[ "$unauthorized" == 401 ]] || { printf 'Unauthenticated update access was not rejected. Stop and inspect the service.\n' >&2; exit 1; }

# Stream the seed into the running container as its non-root user. The publication
# token stays inside the service; only the read token is displayed for the phone.
docker compose -p "$PROJECT" exec -T pockethub node --input-type=module -e \
    'import {mkdir} from "node:fs/promises"; await mkdir("/data/incoming", {recursive:true, mode:0o700});'
keep_release=true
if [[ -f "$SOURCE/seed.apk" && -f "$SOURCE/seed-release.json" ]]; then
    keep_release=false
    docker compose -p "$PROJECT" exec -T pockethub sh -c 'umask 077; cat > /data/incoming/seed.apk' < "$SOURCE/seed.apk"
    docker compose -p "$PROJECT" exec -T pockethub sh -c 'umask 077; cat > /data/incoming/seed-release.json' < "$SOURCE/seed-release.json"
fi
docker compose -p "$PROJECT" exec -T -e "KEEP_RELEASE=$keep_release" -e "SHOW_LIBRARY_TOKEN=$SHOW_LIBRARY_TOKEN" pockethub node --input-type=module -e '
import {readFile, unlink} from "node:fs/promises";
import {createHash} from "node:crypto";
let meta=null, apk=null;
if(process.env.KEEP_RELEASE !== "true") {
  meta=JSON.parse(await readFile("/data/incoming/seed-release.json", "utf8"));
  apk=await readFile("/data/incoming/seed.apk");
  if(createHash("sha256").update(apk).digest("hex") !== meta.sha256) throw Error("Transferred APK checksum mismatch");
}
const root="http://127.0.0.1:8092";
const headers={Authorization:`Bearer ${process.env.READ_TOKEN}`};
const previous=await fetch(root+"/v1/update", {headers});
let latest;
if(previous.ok) latest=await previous.json();
else if(previous.status !== 404) throw Error("Authenticated manifest check failed: "+previous.status);
if(meta && (!latest || latest.versionCode < meta.versionCode)) {
  const pub=await fetch(root+"/v1/apk", {method:"PUT", headers:{Authorization:`Bearer ${process.env.PUBLISH_TOKEN}`, "Content-Type":"application/vnd.android.package-archive", "X-Version-Code":String(meta.versionCode), "X-Version-Name":meta.versionName,
    "X-Release-Notes-Base64":Buffer.from(meta.changelog || "").toString("base64"), "X-Source-Commit":meta.commit || ""}, body:apk});
  if(!pub.ok) throw Error("APK publication failed: "+pub.status);
  latest=await pub.json();
} else if(meta && latest.versionCode === meta.versionCode && latest.sha256 !== meta.sha256) throw Error("Existing version has different APK bytes; refusing to replace");
if(!latest) throw Error("No published APK exists. Run the initial setup with a verified release artifact first.");
const manifest=await fetch(root+"/v1/update", {headers});
if(!manifest.ok) throw Error("Manifest verification failed");
const release=await manifest.json();
const download=await fetch(root+release.apkPath, {headers:{...headers,"If-Match":`"${release.sha256}"`}});
if(!download.ok) throw Error("Download verification failed");
const bytes=Buffer.from(await download.arrayBuffer());
if(bytes.length !== release.size || createHash("sha256").update(bytes).digest("hex") !== release.sha256) throw Error("Published APK verification failed");
if(meta) { await unlink("/data/incoming/seed.apk"); await unlink("/data/incoming/seed-release.json"); }
console.log(`VERIFIED: PocketHub ${release.versionName} (code ${release.versionCode}), authenticated manifest and APK download.`);
const publishing=await fetch(root+"/v1/publishing", {headers});
if(publishing.ok) { const status=await publishing.json(); console.log("Automatic publishing: "+(status.enabled ? "enabled (checks main every 2 minutes)" : "disabled")); if(status.error) console.log("GitHub sync: "+status.error); }
console.log("\nPHONE SETTINGS\nUpdate URL: http://100.96.25.125:8092\nREAD TOKEN: "+process.env.READ_TOKEN);
if(process.env.SHOW_LIBRARY_TOKEN === "true") console.log("\nGAMING PC (Playnite library sync)\nLibrary URL: http://100.96.25.125:8092\nLIBRARY TOKEN: "+process.env.LIBRARY_TOKEN);
console.log("\nKeep Tailscale connected. Save settings, then Check for updates > Download update > Install update.");
'
printf '\nUpdater installed in %s. Automatic restart enabled.\n' "$DEST"
