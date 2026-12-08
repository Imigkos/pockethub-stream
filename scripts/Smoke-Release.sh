#!/usr/bin/env bash
# Exercise the fully optimised APK from outside its process, without test libraries.
set -euo pipefail
package=com.pockethub.launcher
adb install -r "$1" > /dev/null
adb shell pm clear "$package" > /dev/null
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell am start -W -n "$package/.MainActivity" > /dev/null
page() {
  local marker=$1
  for attempt in $(seq 1 5); do
    adb shell uiautomator dump /sdcard/pockethub-smoke.xml > /dev/null 2>&1 || true
    if adb exec-out cat /sdcard/pockethub-smoke.xml | grep -q "$marker"; then
      printf 'RELEASE_SMOKE: %s verified\n' "$marker"
      return 0
    fi
    sleep 1
  done
  adb shell dumpsys activity activities | tail -35
  adb logcat -d -t 150
  echo "Release UI did not display $marker" >&2
  return 1
}
page Playnite
adb shell input keyevent 103
page Recent
adb shell input keyevent 103
page 'No local games'
adb shell input keyevent 108
page 'Media volume'
adb shell am force-stop "$package"
adb shell pm clear "$package" > /dev/null
