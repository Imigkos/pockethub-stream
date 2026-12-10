#!/usr/bin/env bash
# Same emulator and black-box journey; no instrumentation inside the app process.
set -euo pipefail
apk=$1
label=$2
package=${PACKAGE:-com.pockethub.stream}
output="$RUNNER_TEMP/footprint-$label.txt"
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
# Profile normal animations; native UI tests restore their deterministic scale below.
adb shell settings put global animator_duration_scale 1
adb install -r "$apk" > /dev/null
adb shell pm clear "$package" > /dev/null
adb shell am start -W -n "$package/com.pockethub.launcher.MainActivity" > /dev/null
sleep 8
printf '%s | APK bytes: %s\n' "$label" "$(stat -c %s "$apk")" | tee "$output"
sample() {
  printf '\n%s\n' "$1" >> "$output"
  adb shell dumpsys meminfo "$package" >> "$output"
}
sample 'Home settled'
adb shell dumpsys gfxinfo "$package" reset > /dev/null
sleep 8
printf '\nIdle frame count over 8 seconds\n' >> "$output"
adb shell dumpsys gfxinfo "$package" | grep -E 'Total frames rendered|Janky frames' >> "$output"
for n in $(seq 1 8); do
  adb shell input keyevent 103
  adb shell input keyevent 103
  adb shell input keyevent 103
done
sleep 3
sample 'After 8 Home / Apps / Emulation round trips'
adb shell am start -a android.settings.SETTINGS > /dev/null
sleep 5
sample 'PocketHub in background'
cat "$output"
adb shell am force-stop "$package"
adb shell pm clear "$package" > /dev/null
adb shell settings put global animator_duration_scale 0
