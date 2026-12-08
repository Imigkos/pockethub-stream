#!/usr/bin/env bash
set -euo pipefail
umask 077
payload_dir=$(cd -- "$(dirname -- "$0")" && pwd)
install_dir="$HOME/pockethub-romm"
bind_ip=${ROMM_SETUP_BIND_IP:-100.96.25.125}
for tool in docker openssl curl python3; do command -v "$tool" >/dev/null || { echo "Missing required tool: $tool" >&2; exit 1; }; done
docker compose version >/dev/null
python3 - "$bind_ip" <<'PY'
import ipaddress, sys
ip = ipaddress.ip_address(sys.argv[1])
assert ip.version == 4 and (ip.is_private or ip in ipaddress.ip_network('100.64.0.0/10')) and not ip.is_unspecified and not ip.is_multicast, 'Use a LAN/Tailscale IPv4 address'
PY
if [ -e "$install_dir" ] && [ ! -f "$install_dir/.pockethub-romm" ]; then
  echo 'Existing ~/pockethub-romm is not a PocketHub installation. Kept untouched.' >&2; exit 1
fi
if [ ! -d "$install_dir" ]; then
  python3 - "$bind_ip" <<'PY'
import socket, sys
with socket.socket() as s:
    s.bind((sys.argv[1], 8093))
PY
fi
mkdir -p "$install_dir/library/roms/gba" "$install_dir/assets" "$install_dir/config"
touch "$install_dir/.pockethub-romm"
if [ ! -f "$install_dir/.env" ]; then
  {
    printf 'ROMM_BIND_IP=%s\n' "$bind_ip"
    printf 'ROMM_DB_PASSWORD=%s\n' "$(openssl rand -hex 32)"
    printf 'ROMM_DB_ROOT_PASSWORD=%s\n' "$(openssl rand -hex 32)"
    printf 'ROMM_AUTH_SECRET_KEY=%s\n' "$(openssl rand -hex 32)"
  } > "$install_dir/.env"
fi
chmod 600 "$install_dir/.env"
cp "$payload_dir/compose.yaml" "$install_dir/compose.yaml"
if [ ! -f "$install_dir/config/config.yml" ]; then cp "$payload_dir/config.yml" "$install_dir/config/config.yml"; fi
cd "$install_dir"
docker compose config --quiet
docker compose up -d
# Read only the non-secret bind setting, never source or print the credentials file.
bind_ip=$(sed -n 's/^ROMM_BIND_IP=//p' .env)
ready=0
for _ in $(seq 1 90); do
  if curl --silent --fail --max-time 4 "http://$bind_ip:8093/openapi.json" -o /dev/null; then ready=1; break; fi
  sleep 4
done
if [ "$ready" != 1 ]; then
  docker compose ps
  echo 'RomM did not become ready. Check: cd ~/pockethub-romm && docker compose logs --tail 80 romm' >&2
  exit 1
fi
printf '\nVERIFIED: RomM API is responding.\nRomM URL: http://%s:8093\n' "$bind_ip"
printf 'GBA ROM folder: %s/library/roms/gba\n' "$install_dir"
printf '%s\n' 'Open RomM while connected to Tailscale, create its first administrator, upload your .gba games and run a full scan.'
printf '%s\n' 'Create a PocketHub client API token with platforms.read and roms.read. Pair it in Emulation > Library setup > RomM connection.'
printf '%s\n' 'Database credentials are stored privately in .env. Existing APK updater and saves were not changed.'
