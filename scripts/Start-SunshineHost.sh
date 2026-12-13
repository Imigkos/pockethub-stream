#!/usr/bin/env bash
# CI test host for the streaming trial: Sunshine (GameStream host, GPLv3) on the Ubuntu runner,
# capturing a virtual X display with software H.264 encoding. The Android emulator reaches it at 10.0.2.2.
# Apollo itself is Windows-only; Sunshine speaks the same protocol, so this covers pairing, RTSP, video,
# audio and input, but not Apollo-only features (virtual display, client permissions, OTP pairing).
#
# Usage: Start-SunshineHost.sh start <user> <password>   |   Start-SunshineHost.sh logs
set -euo pipefail
work="${RUNNER_TEMP:-/tmp}/sunshine"
conf="$work/sunshine.conf"
log="$work/sunshine.log"
asset="${SUNSHINE_DEB:-sunshine-ubuntu-22.04-amd64.deb}"
release="${SUNSHINE_RELEASE:-latest}"

case "${1:-}" in
  start)
    user=$2 password=$3
    mkdir -p "$work"
    # Asset names change between releases, so pick the Ubuntu 22.04 amd64 .deb from the release's asset list.
    api="https://api.github.com/repos/LizardByte/Sunshine/releases/$([ "$release" = latest ] && echo latest || echo "tags/$release")"
    auth=(); [ -n "${GITHUB_TOKEN:-}" ] && auth=(-H "Authorization: Bearer $GITHUB_TOKEN")
    curl -fsSL --retry 3 "${auth[@]}" "$api" > "$work/release.json"
    url=$(python3 - "$work/release.json" "$asset" <<'PY'
import json, re, sys
release = json.load(open(sys.argv[1])); wanted = sys.argv[2]
names = [a['name'] for a in release['assets']]
pick = [a for a in release['assets'] if a['name'] == wanted] or \
       [a for a in release['assets'] if re.search(r'ubuntu[-_]?22\.04.*amd64.*\.deb$', a['name'])]
if not pick:
    sys.exit('No Ubuntu 22.04 amd64 .deb in Sunshine ' + release['tag_name'] + ': ' + ', '.join(names))
print(pick[0]['browser_download_url'])
PY
)
    echo "Sunshine package: $url"
    asset=$(basename "$url")
    curl -fsSL --retry 3 -o "$work/$asset" "$url"
    sudo apt-get update -qq
    # shellcheck disable=SC2024 # the log goes to this runner's own temp folder, which needs no sudo
    sudo apt-get install -y -qq xvfb x11-xserver-utils pulseaudio dbus-x11 "$work/$asset" > "$work/apt.log" 2>&1 || { tail -50 "$work/apt.log"; exit 1; }
    sunshine --version 2>/dev/null | head -1 || dpkg -s sunshine | grep '^Version'

    # Virtual input devices for the client's controller, mouse and keyboard.
    sudo modprobe uinput || true
    [ -e /dev/uinput ] && sudo chmod 666 /dev/uinput || echo 'No /dev/uinput: input will not be injected (video and audio still stream)'

    # A display that changes every frame, so the encoder always has work.
    Xvfb :99 -screen 0 1280x720x24 -nolisten tcp > "$work/xvfb.log" 2>&1 &
    export DISPLAY=:99
    # The runner is busy booting the emulator, so Xvfb can be slow to come up. Sunshine must not
    # start before it does, or X11 capture fails and the host has no encoder.
    ready=no
    for _ in $(seq 1 60); do xsetroot -solid '#203040' 2>/dev/null && { ready=yes; break; }; sleep 0.5; done
    [ "$ready" = yes ] || { echo 'Xvfb did not come up' >&2; cat "$work/xvfb.log" >&2; exit 1; }
    ( colors=('#203040' '#d3f779' '#10151d' '#ff8844'); i=0
      while true; do xsetroot -solid "${colors[$((i % 4))]}" 2>/dev/null || true; i=$((i + 1)); sleep 0.1; done ) &

    pulseaudio --start --exit-idle-time=-1 || echo 'PulseAudio did not start: the stream will have no audio'

    cat > "$conf" <<EOF
sunshine_name = PocketHub CI host
capture = x11
encoder = software
sw_preset = ultrafast
origin_web_ui_allowed = wan
upnp = disabled
# No desktop session on the runner: the tray icon aborts Sunshine without one.
system_tray = disabled
min_log_level = info
file_state = $work/sunshine_state.json
credentials_file = $work/sunshine_state.json
file_apps = $work/apps.json
pkey = $work/credentials/cakey.pem
cert = $work/credentials/cacert.pem
log_path = $log
EOF
    cat > "$work/apps.json" <<'EOF'
{ "env": {}, "apps": [ { "name": "Desktop", "image-path": "desktop.png" } ] }
EOF
    # The package grants cap_sys_admin for KMS capture. This host captures X11, and with the capability
    # Sunshine probes DRM devices the runner doesn't have, so run it as a plain user process.
    bin=$(readlink -f "$(command -v sunshine)")
    sudo setcap -r "$bin" 2>/dev/null || true
    mkdir -p "$work/credentials"
    sunshine "$conf" --creds "$user" "$password" > "$work/creds.log" 2>&1 || { cat "$work/creds.log"; exit 1; }
    ulimit -c 0
    # A D-Bus session as well, in case this Sunshine version ignores system_tray.
    # Started up to three times: if X11 capture or the encoder fails at startup, Sunshine keeps
    # running but can't stream, so check its log for that and start it again.
    for try in 1 2 3; do
      : > "$log"
      DISPLAY=:99 nohup dbus-run-session -- sunshine "$conf" > "$work/stdout.log" 2>&1 &
      pid=$!
      up=no
      for _ in $(seq 1 60); do
        if curl -fsk -o /dev/null https://localhost:47990/ 2>/dev/null || curl -fs -o /dev/null http://localhost:47989/serverinfo; then
          up=yes; break
        fi
        sleep 1
      done
      if [ "$up" = yes ] && ! grep -qE 'Unable to find display or encoder|Video failed to find working encoder' "$log" "$work/stdout.log"; then
        echo "Sunshine is up (start $try)"; curl -s http://localhost:47989/serverinfo | head -c 600; echo; exit 0
      fi
      echo "Sunshine start $try failed; log:"; grep -E 'Error|Fatal' "$work/stdout.log" | tail -10 || true
      kill "$pid" 2>/dev/null || true; pkill -x sunshine 2>/dev/null || true; sleep 3
    done
    echo 'Sunshine did not start' >&2
    echo '--- stdout'; tail -120 "$work/stdout.log" 2>/dev/null || true
    echo '--- log'; tail -120 "$log" 2>/dev/null || true
    echo '--- creds'; cat "$work/creds.log" 2>/dev/null || true
    exit 1
    ;;
  logs)
    tail -n 300 "$log" "$work/stdout.log" 2>/dev/null || true
    ;;
  *) echo "usage: $0 start <user> <password> | logs" >&2; exit 2 ;;
esac
