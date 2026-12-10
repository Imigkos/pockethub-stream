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
    if [ "$release" = latest ]; then url="https://github.com/LizardByte/Sunshine/releases/latest/download/$asset"
    else url="https://github.com/LizardByte/Sunshine/releases/download/$release/$asset"; fi
    curl -fsSL --retry 3 -o "$work/$asset" "$url"
    sudo apt-get update -qq
    sudo apt-get install -y -qq xvfb x11-xserver-utils pulseaudio "$work/$asset" > "$work/apt.log" 2>&1 || { tail -50 "$work/apt.log"; exit 1; }
    sunshine --version 2>/dev/null | head -1 || dpkg -s sunshine | grep '^Version'

    # Virtual input devices for the client's controller, mouse and keyboard.
    sudo modprobe uinput || true
    [ -e /dev/uinput ] && sudo chmod 666 /dev/uinput || echo 'No /dev/uinput: input will not be injected (video and audio still stream)'

    # A display that changes every frame, so the encoder always has work.
    Xvfb :99 -screen 0 1280x720x24 -nolisten tcp > "$work/xvfb.log" 2>&1 &
    export DISPLAY=:99
    for _ in $(seq 1 20); do xsetroot -solid '#203040' 2>/dev/null && break; sleep 0.5; done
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
    sunshine "$conf" --creds "$user" "$password" > "$work/creds.log" 2>&1 || { cat "$work/creds.log"; exit 1; }
    DISPLAY=:99 nohup sunshine "$conf" > "$work/stdout.log" 2>&1 &
    for _ in $(seq 1 60); do
      if curl -fsk -o /dev/null https://localhost:47990/ 2>/dev/null || curl -fs -o /dev/null http://localhost:47989/serverinfo; then
        echo "Sunshine is up"; curl -s http://localhost:47989/serverinfo | head -c 600; echo; exit 0
      fi
      sleep 1
    done
    echo 'Sunshine did not start' >&2
    tail -80 "$work/stdout.log" "$log" 2>/dev/null || true
    exit 1
    ;;
  logs)
    tail -n 300 "$log" "$work/stdout.log" 2>/dev/null || true
    ;;
  *) echo "usage: $0 start <user> <password> | logs" >&2; exit 2 ;;
esac
