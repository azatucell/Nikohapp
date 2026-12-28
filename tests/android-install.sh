#!/usr/bin/env bash
set -euo pipefail
new="$(find distribution -name '*.apk' -print -quit)"
old="$(find previous -name '*.apk' -print -quit)"
pkg=uz.nikohapp
test -n "$new" && test -n "$old"
adb wait-for-device
adb shell input keyevent 82 || true
adb shell svc wifi disable || true
adb shell svc data disable || true
function launch_and_check() {
  adb logcat -c
  adb shell am force-stop "$pkg"
  adb shell am start -W -n "$pkg/.MainActivity" | tr -d '\r' | tee /tmp/nikoh-start.txt
  grep -F 'Status: ok' /tmp/nikoh-start.txt
  sleep 3
  adb shell ps | grep -F "$pkg"
  adb shell uiautomator dump /sdcard/nikoh.xml
  adb pull /sdcard/nikoh.xml /tmp/nikoh.xml
  grep -F 'text="nikoh."' /tmp/nikoh.xml
  grep -F "package=\"$pkg\"" /tmp/nikoh.xml
  if adb logcat -d -s AndroidRuntime:E | grep -F "Process: $pkg"; then
    echo "Nikohapp crashed"; exit 1
  fi
}
echo "Android API $(adb shell getprop ro.build.version.sdk)"
echo "Clean install:"
adb install "$new" 2>&1 | tr -d '\r' | tee /tmp/nikoh-install.txt
grep -E '^[[:space:]]*Success[[:space:]]* /tmp/nikoh-install.txt
launch_and_check
adb uninstall "$pkg"
echo "Previous version install:"
adb install "$old" 2>&1 | tr -d '\r' | tee /tmp/nikoh-install.txt
grep -Fx Success /tmp/nikoh-install.txt
launch_and_check
echo "In-place upgrade:"
adb install -r "$new" 2>&1 | tr -d '\r' | tee /tmp/nikoh-install.txt
grep -Fx Success /tmp/nikoh-install.txt
launch_and_check
adb shell dumpsys package "$pkg" | grep -F "versionCode=$((1000+GITHUB_RUN_NUMBER))"
echo "PASS: clean install, launch, in-place update, updated launch"
 /tmp/nikoh-install.txt
launch_and_check
adb uninstall "$pkg"
echo "Previous version install:"
adb install "$old" 2>&1 | tr -d '\r' | tee /tmp/nikoh-install.txt
grep -E '^[[:space:]]*Success[[:space:]]* /tmp/nikoh-install.txt
launch_and_check
echo "In-place upgrade:"
adb install -r "$new" 2>&1 | tr -d '\r' | tee /tmp/nikoh-install.txt
grep -Fx Success /tmp/nikoh-install.txt
launch_and_check
adb shell dumpsys package "$pkg" | grep -F "versionCode=$((1000+GITHUB_RUN_NUMBER))"
echo "PASS: clean install, launch, in-place update, updated launch"
 /tmp/nikoh-install.txt
launch_and_check
echo "In-place upgrade:"
adb install -r "$new" 2>&1 | tr -d '\r' | tee /tmp/nikoh-install.txt
grep -E '^[[:space:]]*Success[[:space:]]* /tmp/nikoh-install.txt
launch_and_check
adb shell dumpsys package "$pkg" | grep -F "versionCode=$((1000+GITHUB_RUN_NUMBER))"
echo "PASS: clean install, launch, in-place update, updated launch"
 /tmp/nikoh-install.txt
launch_and_check
adb shell dumpsys package "$pkg" | grep -F "versionCode=$((1000+GITHUB_RUN_NUMBER))"
echo "PASS: clean install, launch, in-place update, updated launch"
