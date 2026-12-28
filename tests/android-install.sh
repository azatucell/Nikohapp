#!/usr/bin/env bash
set -euxo pipefail
new="$(find distribution -name '*.apk' -print -quit)"
old="$(find previous -name '*.apk' -print -quit)"
pkg=uz.nikohapp
test -n "$new" && test -n "$old"
adb wait-for-device
adb shell input keyevent 82 || true
adb shell svc wifi disable || true
adb shell svc data disable || true
install_apk() {
  adb install "$@"
  adb shell pm path "$pkg" | grep -F 'package:'
}
launch_and_check() {
  adb logcat -c
  adb shell am force-stop "$pkg"
  adb shell am start -W -n "$pkg/.MainActivity" | tee /tmp/nikoh-start.txt
  grep -F 'Status: ok' /tmp/nikoh-start.txt
  sleep 3
  adb logcat -d -s AndroidRuntime:E > /tmp/nikoh-runtime.txt
  cat /tmp/nikoh-runtime.txt
  if grep -F "Process: $pkg" /tmp/nikoh-runtime.txt; then
    echo "Nikohapp crashed"; exit 1
  fi
  adb shell dumpsys activity activities > /tmp/nikoh-activities.txt
  adb shell dumpsys window windows > /tmp/nikoh-windows.txt
  grep -E 'mResumedActivity|topResumedActivity|ResumedActivity' /tmp/nikoh-activities.txt || true
  grep -E 'mCurrentFocus|mFocusedApp' /tmp/nikoh-windows.txt || true
  if ! grep -E 'mResumedActivity|topResumedActivity|ResumedActivity' /tmp/nikoh-activities.txt | grep -F "$pkg/.MainActivity"; then
    grep -E 'mCurrentFocus|mFocusedApp' /tmp/nikoh-windows.txt | grep -F "$pkg"
  fi
  adb exec-out screencap -p > /tmp/nikoh-screen.png
  python3 - <<'PY'
import pathlib
p=pathlib.Path('/tmp/nikoh-screen.png').read_bytes()
assert p.startswith(b'\x89PNG\r\n\x1a\n') and len(p)>2000, 'No usable screen capture'
PY
}
echo "Android API $(adb shell getprop ro.build.version.sdk)"
echo "Clean install:"
install_apk "$new"
launch_and_check
adb uninstall "$pkg"
echo "Previous version install:"
install_apk "$old"
launch_and_check
echo "In-place upgrade:"
install_apk -r "$new"
launch_and_check
adb shell dumpsys package "$pkg" | grep -F "versionCode=$((1000+GITHUB_RUN_NUMBER))"
echo "PASS: clean install, launch, in-place update, updated launch"
