#!/usr/bin/env bash
# Runs inside the emulator (see .github/workflows/ui-tests.yml).
#   1. Make the emulator look like Wayne's Galaxy A54: 1080x2340, with the given density and font size.
#   2. Screen tests (app/src/androidTest): tap through every screen and check for crashes or getting stuck.
#   3. Update test (one pass only): WayneUI installs a newer build over itself (update-test.sh).
#   4. Monkey test: thousands of random taps, swipes and Back/Home presses, then check WayneUI is
#      still alive and comes back on Home.
# Env: DENSITY, FONT_SCALE, MONKEY_EVENTS, MONKEY_SEED.
set -euo pipefail
PKG=app.waynephone
OUT=ui-test-results
mkdir -p "$OUT"

adb shell wm size 1080x2340
adb shell wm density "$DENSITY"
adb shell settings put system font_scale "$FONT_SCALE"
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell settings put system screen_off_timeout 1800000
adb shell svc power stayon true
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard || true
# Wayne's phone uses the Back / Home / Recents buttons, not swipe gestures.
adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton || true
echo "Screen: $(adb shell wm size | tr -d '\r') $(adb shell wm density | tr -d '\r') font_scale=$FONT_SCALE"

# ---- Screen tests ----
adb logcat -c || true
status=0
# AuditTour and LayoutShots only take screenshots (see ux-audit.yml), so they're left out here.
./gradlew :app:connectedDebugAndroidTest --stacktrace \
  -Pandroid.testInstrumentationRunnerArguments.notClass=$PKG.AuditTour,$PKG.LayoutShots || status=$?
adb logcat -d > "$OUT/logcat-screen-tests.txt" || true
# Seconds per test, and any failures, straight into the log.
python3 - <<'PY' || true
import glob, re, html
for f in glob.glob("app/build/outputs/androidTest-results/connected/**/TEST-*.xml", recursive=True):
    x = open(f).read()
    for m in re.finditer(r'<testcase name="([^"]+)" classname="([^"]+)" time="([^"]+)"(.*?)(?:/>|</testcase>)', x, re.S):
        failed = "<failure" in m.group(4)
        print(f"{float(m.group(3)):6.1f}s  {'FAIL' if failed else 'ok  '}  {m.group(2).split('.')[-1]}.{m.group(1)}")
        if failed:
            print("        " + html.unescape(re.search(r'<failure[^>]*>(.*?)</failure>', m.group(4), re.S).group(1))[:1500].replace("\n", "\n        "))
PY
if [ "$status" -ne 0 ]; then
  echo "::error::Screen tests failed (details above and in the test report artifact)."
fi

# ---- Monkey test ----
./gradlew :app:installDebug
adb shell cmd package set-home-activity "$PKG/.MainActivity"
adb shell cmd notification allow_listener "$PKG/$PKG.data.UnreadListener" || true
adb shell input keyevent KEYCODE_HOME
sleep 2
adb logcat -c || true

if [ "$FONT_SCALE" = "2.0" ]; then
  bash .github/scripts/update-test.sh || status=1
  adb logcat -d > "$OUT/logcat-update.txt" || true
  adb shell input keyevent KEYCODE_WAKEUP
  adb logcat -c || true
fi

echo "Monkey: $MONKEY_EVENTS events, seed $MONKEY_SEED (re-run with the same seed to replay)."
# Taps, swipes, Back/Home/volume keys; launching other apps is blocked (-p). A crash in some other
# app (the emulator's own launcher, say) doesn't stop the run; only WayneUI's crashes fail it.
# Large throttle-free runs can look like an ANR on a slow emulator, so a small delay between events.
set +e
adb shell monkey -p "$PKG" -s "$MONKEY_SEED" --throttle 75 \
  --pct-touch 55 --pct-motion 20 --pct-nav 5 --pct-majornav 5 --pct-syskeys 10 --pct-appswitch 5 --pct-anyevent 0 \
  --ignore-crashes --ignore-timeouts -v "$MONKEY_EVENTS" > "$OUT/monkey.txt" 2>&1
monkey_status=$?
set -e
adb logcat -d > "$OUT/logcat-monkey.txt" || true
adb logcat -d -b crash > "$OUT/crashes.txt" || true
tail -n 20 "$OUT/monkey.txt"

failed=0
if [ "$monkey_status" -ne 0 ] || ! grep -q "Monkey finished" "$OUT/monkey.txt"; then
  echo "::error::Monkey test stopped early (exit $monkey_status). See monkey.txt in the artifact."
  failed=1
fi
if grep -qE "// (CRASH|NOT RESPONDING): $PKG( |$)" "$OUT/monkey.txt"; then
  echo "::error::WayneUI crashed or froze during the monkey test:"
  grep -A 30 -E "// (CRASH|NOT RESPONDING): $PKG" "$OUT/monkey.txt" | head -60
  failed=1
fi
if grep -qE "Process: $PKG(, |$)" "$OUT/crashes.txt"; then
  echo "::error::WayneUI crash in the log:"
  cat "$OUT/crashes.txt" | head -60
  failed=1
fi

# Not stuck: Home brings WayneUI back to the front.
adb shell input keyevent KEYCODE_HOME
sleep 3
front=$(adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" | head -1 | tr -d "\r" || true)
echo "In front after Home: $front"
if [[ "$front" != *"$PKG/.MainActivity"* ]]; then
  echo "::error::After the monkey test, Home didn't bring WayneUI back (in front: $front)."
  failed=1
fi
adb shell screencap -p /sdcard/after-monkey.png && adb pull /sdcard/after-monkey.png "$OUT/after-monkey.png" || true
[ "$status" -ne 0 ] && failed=1
exit "$failed"
