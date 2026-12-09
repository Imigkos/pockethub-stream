#!/usr/bin/env bash
# CI emulator: `prepare` builds a cached quick-boot snapshot once, `launch` starts from it in the background,
# `ready` waits for boot and applies the console's landscape settings.
set -euo pipefail
export ANDROID_AVD_HOME="${ANDROID_AVD_HOME:-$HOME/.android/avd}"
image="${EMULATOR_IMAGE:-system-images;android-30;aosp_atd;x86_64}"
log="$RUNNER_TEMP/emulator.log"
emulator=("$ANDROID_HOME/emulator/emulator" -avd PocketHub -cores 2 -memory 2048 -no-window -no-audio -no-boot-anim
  -gpu swiftshader_indirect -camera-back none -no-snapshot-save)

boot_wait() {
  timeout 120 adb wait-for-device
  for _ in $(seq 1 90); do
    if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; then return 0; fi
    sleep 2
  done
  tail -80 "$log" || true
  echo 'Emulator did not finish booting' >&2
  return 1
}
console_settings() {
  adb shell wm size 720x1280
  adb shell wm density 240
  adb shell settings put system accelerometer_rotation 0
  adb shell settings put system user_rotation 1
  adb shell settings put secure show_ime_with_hard_keyboard 1
  adb shell settings put global window_animation_scale 0
  adb shell settings put global transition_animation_scale 0
  adb shell settings put global animator_duration_scale 0
  adb shell settings put system screen_off_timeout 1800000
  adb shell svc power stayon true
  adb shell input keyevent 82
  adb shell input keyevent KEYCODE_WAKEUP
  adb shell wm dismiss-keyguard
}

case "${1:-}" in
  prepare)
    sudo chmod 666 /dev/kvm
    mkdir -p "$ANDROID_AVD_HOME"
    echo no | avdmanager create avd -n PocketHub -d pixel_2 -p "$ANDROID_AVD_HOME/PocketHub.avd" -k "$image" --force
    printf 'avd.ini.encoding=UTF-8\npath=%s/PocketHub.avd\ntarget=android-30\n' "$ANDROID_AVD_HOME" > "$ANDROID_AVD_HOME/PocketHub.ini"
    "${emulator[@]}" -no-snapshot-load > "$log" 2>&1 &
    boot_wait
    console_settings
    sleep 5
    adb emu avd snapshot save ci
    adb emu kill
    for _ in $(seq 1 30); do pgrep -f 'qemu-system' > /dev/null || break; sleep 1; done
    ;;
  launch)
    sudo chmod 666 /dev/kvm
    # Fall back to a cold boot automatically if the cached snapshot no longer matches the emulator.
    "${emulator[@]}" -snapshot ci > "$log" 2>&1 &
    ;;
  ready)
    boot_wait
    console_settings
    ;;
  *) echo "usage: $0 prepare|launch|ready" >&2; exit 2 ;;
esac
