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

adb shell wm size 1080x2340; adb shell wm density "$DENSITY"; adb shell settings put system font_scale "$FONT_SCALE"
for t in GuidedTourTest LayoutShots; do
  echo "#### $t"
  timeout 280 adb shell am instrument -w -e class $PKG.$t $PKG.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | head -40
done
exit 0
