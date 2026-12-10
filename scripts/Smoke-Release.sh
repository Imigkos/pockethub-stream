#!/usr/bin/env bash
# Exercise the fully optimised APK from outside its process, without test libraries.
set -euo pipefail
package=${PACKAGE:-com.pockethub.stream}
adb install -r "$1" > /dev/null
adb shell pm clear "$package" > /dev/null
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell am start -W -n "$package/com.pockethub.launcher.MainActivity" > /dev/null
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
tap_text() {
  local point
  point=$(adb exec-out cat /sdcard/pockethub-smoke.xml | python3 -c '
import re, sys, xml.etree.ElementTree as ET
label = sys.argv[1]
for node in ET.fromstring(sys.stdin.read()).iter("node"):
    if node.get("text") == label or node.get("content-desc") == label:
        x1,y1,x2,y2 = map(int, re.findall(r"[0-9]+", node.get("bounds")))
        print((x1+x2)//2, (y1+y2)//2)
        break
else:
    raise SystemExit("Missing control: " + label)
' "$1")
  adb shell input tap $point
}
page Playnite
tap_text 'Browse apps'
page 'All apps'
adb shell input keyevent 4
page Playnite
tap_text Emulation
page 'Recently played'
tap_text 'Recently played'
page 'No recent games'
adb shell input keyevent 4
page 'Recently played'
adb shell input keyevent 4
page Playnite
adb shell input keyevent 108
page 'Media volume'
adb shell am force-stop "$package"
adb shell pm clear "$package" > /dev/null
