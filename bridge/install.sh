#!/usr/bin/env bash
# Installs or updates the home service on hserver. Run it from a copy of this bridge folder:
#   scp -r bridge hserver:pockethub-bridge && ssh -t hserver bash pockethub-bridge/install.sh
# Settings and data in ~/pockethub-updater (the folder and Compose project keep their first name) are kept.
set -euo pipefail
umask 077
SOURCE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
DEST="$HOME/pockethub-updater"
PROJECT=pockethub-updater
BIND_IP="${POCKET_BIND_IP:-100.96.25.125}"

ip -o -4 addr show | awk '{sub(/\/.*/, "", $4); print $4}' | grep -Fxq "$BIND_IP" || {
    printf 'This server has no address %s. Check Tailscale, or set POCKET_BIND_IP.\n' "$BIND_IP" >&2; exit 1; }
mkdir -p "$DEST/data"
if [[ ! -e "$DEST/.env" ]]; then
    printf 'POCKET_BIND_IP=%s\nREAD_TOKEN=%s\nWAKE_ENABLED=false\n' "$BIND_IP" "$(openssl rand -hex 32)" > "$DEST/.env"
fi
grep -q '^LIBRARY_TOKEN=.\+' "$DEST/.env" || printf 'LIBRARY_TOKEN=%s\n' "$(openssl rand -hex 32)" >> "$DEST/.env"
chmod 600 "$DEST/.env"
rm -f -- "$DEST/auto-publisher.mjs" "$DEST/artifact.mjs"
for file in server.mjs library.mjs stats.mjs package.json Dockerfile compose.yaml; do cp -- "$SOURCE/$file" "$DEST/$file"; done
[[ "$(stat -c %u "$DEST/data")" == 1000 ]] || sudo chown 1000:1000 "$DEST/data"

cd "$DEST"
docker compose -p "$PROJECT" up -d --build --remove-orphans
for attempt in {1..20}; do
    if curl --noproxy '*' -fsS --max-time 3 "http://$BIND_IP:8092/health" > /dev/null; then
        printf '\nRunning at http://%s:8092\n' "$BIND_IP"
        printf 'Handheld (Settings > Advanced > Home server read token): %s\n' "$(sed -n 's/^READ_TOKEN=//p' .env)"
        printf 'Gaming PC (Playnite library token): %s\n' "$(sed -n 's/^LIBRARY_TOKEN=//p' .env)"
        exit 0
    fi
    sleep 1
done
printf 'The service did not answer its health check.\n' >&2
docker compose -p "$PROJECT" logs --tail=30
exit 1
