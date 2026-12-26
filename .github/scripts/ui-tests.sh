#!/usr/bin/env bash
# TEMPORARY stress run.
set -uo pipefail
PKG=app.waynephone
adb shell settings put global window_animation_scale 0
adb shell svc power stayon true
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard || true
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
for c in StressOldRule StressNewRule StressRealApp StressOldRule; do
  adb logcat -c
  echo "#### $c"
  timeout 300 adb shell am instrument -w -e class $PKG.$c $PKG.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | head -30
  echo "#### $c last: $(adb logcat -d -s StartStress:I | tail -1)"
  adb logcat -d -b crash | grep -A40 "Process: $PKG" | head -45
  adb shell am force-stop $PKG
done

echo "#### hanging test"
if [ "$DENSITY" = 450 ]; then T=GuidedTourTest#openedFromSetupAndLeftWithBack; else T=GuidedTourTest; fi
adb root; sleep 3; adb wait-for-device
adb shell wm size 1080x2340; adb shell wm density "$DENSITY"; adb shell settings put system font_scale "$FONT_SCALE"
adb shell am instrument -w -r -e class $PKG.$T $PKG.test/androidx.test.runner.AndroidJUnitRunner > /tmp/hang.txt 2>&1 &
P=$!
if [ "$DENSITY" = 450 ]; then sleep 110; else sleep 260; fi
grep -E 'test=|STATUS_CODE|^OK|Error' /tmp/hang.txt
if kill -0 $P 2>/dev/null; then
  for k in 1 2 3; do
    adb shell 'kill -3 $(pidof app.waynephone)'; sleep 5
  done
  for f in $(adb shell 'ls -t /data/anr | head -3' | tr -d '\r'); do
    echo "#### trace $f"
    adb shell cat /data/anr/$f | grep -E -A60 '^"(main|Instr: )' | grep -v '^  | ' | head -130
  done
  adb exec-out screencap -p > /dev/null
  adb shell uiautomator dump /sdcard/d.xml >/dev/null 2>&1; adb shell cat /sdcard/d.xml | grep -o 'text="[^"]\+"' | head -30
  kill $P
fi
exit 0
