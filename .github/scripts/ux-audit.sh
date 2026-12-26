#!/usr/bin/env bash
# UX audit: runs the AuditTour screenshot walk (app/src/androidTest/.../AuditTour.kt) once per
# display zoom / font size setting and collects the shots in ux-audit/<setting>/.
# Runs inside the emulator (see .github/workflows/ux-audit.yml).
set -uo pipefail
PKG=app.waynephone
OUT=ux-audit
mkdir -p "$OUT"
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell wm size 1080x2340
adb shell settings put system screen_off_timeout 1800000
adb shell svc power stayon true
adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton || true

# name density font_scale. A54: 1080x2340, default density 450; the largest display zoom is 540
# (320 dp wide). Font size runs from 0.85 up to 2.0 on Android 14.
for cfg in "zoom-small_font-1.0 405 1.0" "zoom-default_font-1.0 450 1.0" "zoom-default_font-1.3 450 1.3" \
           "zoom-max_font-1.3 540 1.3" "zoom-max_font-2.0 540 2.0"; do
  set -- $cfg
  name=$1; density=$2; font=$3
  echo "::group::$name (density $density, font_scale $font)"
  adb shell wm density "$density"
  adb shell settings put system font_scale "$font"
  adb shell input keyevent KEYCODE_WAKEUP
  adb shell wm dismiss-keyguard || true
  sleep 3
  adb shell rm -rf /sdcard/Android/data/$PKG/files/audit
  adb shell am instrument -w -e class $PKG.AuditTour $PKG.test/androidx.test.runner.AndroidJUnitRunner | tail -20
  mkdir -p "$OUT/$name"
  adb pull /sdcard/Android/data/$PKG/files/audit/. "$OUT/$name/" || echo "::warning::no shots for $name"
  cat "$OUT/$name/failures.txt" 2>/dev/null || true
  echo "::endgroup::"
done
ls -R "$OUT" | head -200
