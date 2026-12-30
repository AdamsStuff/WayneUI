#!/usr/bin/env bash
# Called by ui-tests.sh with WayneUI installed on the emulator: serves a newer build and checks that
# WayneUI (data/Updater.kt) leaves it alone while the screen is on, installs it over itself with no
# prompt once the screen is off, and comes back with its alarms and notification access.
set -euo pipefail
PKG=app.waynephone
JOB=41
SERVE=$(mktemp -d)

version() { adb shell dumpsys package "$PKG" | grep -m1 -oE 'versionCode=[0-9]+' | cut -d= -f2; }
fail() {
  echo "::error::Update test: $1"
  adb logcat -d | grep -E "WayneUpdate|PackageInstaller|JobServiceContext.*$PKG" | tail -40 || true
  exit 1
}

old=$(version)
new=$((old + 1))
GITHUB_RUN_NUMBER=$new ./gradlew -q :app:assembleDebug
cp app/build/outputs/apk/debug/app-debug.apk "$SERVE/WayneUI.apk"
echo "$new $(sha256sum "$SERVE/WayneUI.apk" | cut -d' ' -f1)" > "$SERVE/version.txt"
python3 "$(dirname "$0")/update-server.py" "$SERVE" > "$SERVE.log" 2>&1 &
server=$!
trap 'kill $server 2>/dev/null || true' EXIT

# Answer the first-open questions ahead, so home is in front.
for p in READ_CALENDAR ACCESS_COARSE_LOCATION READ_CALL_LOG CALL_PHONE READ_CONTACTS POST_NOTIFICATIONS; do
  adb shell pm grant "$PKG" "android.permission.$p"
done

# "Allow from this source", and an alarm three hours from now.
adb shell appops set "$PKG" REQUEST_INSTALL_PACKAGES allow
adb shell am force-stop "$PKG"
at=$(( ($(adb shell date +%s | tr -d '\r') + 3 * 3600) ))
hour=$(adb shell date -d "@$at" +%H | tr -d '\r')
printf '%s\n' "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>" \
  "<map><string name=\"list\">0|$((10#$hour))|0|EVERY_DAY|1|Update test</string></map>" > "$SERVE.xml"
adb shell "run-as $PKG sh -c 'mkdir -p /data/user_de/0/$PKG/shared_prefs && cat > /data/user_de/0/$PKG/shared_prefs/alarms.xml'" < "$SERVE.xml"
# The phone's own home screen has run too: after the update it mustn't show instead of WayneUI.
other=$(adb shell cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME \
  | tr -d '\r ' | grep / | grep -v -e "^$PKG/" -e "com.android.settings" | head -1 || true)
[ -n "$other" ] || fail "no other home screen on this emulator to test against"
echo "Other home screen: $other"
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n "$other"
sleep 3
adb shell input keyevent KEYCODE_HOME
sleep 5
alarms() { adb shell dumpsys alarm | grep -c "$PKG.action.RING" || true; }
[ "$(alarms)" -gt 0 ] || fail "the test alarm wasn't set, so this can't check that it survives"

echo "Screen on: must wait."
adb shell cmd jobscheduler run -f "$PKG" "$JOB"
for _ in $(seq 30); do adb logcat -d -s WayneUpdate | grep -q "Hourly check" && break; sleep 2; done
adb logcat -d -s WayneUpdate | grep -q "Hourly check: NOT_NOW" || fail "with the screen on, the check didn't say NOT_NOW"
[ "$(version)" = "$old" ] || fail "it installed with the screen on"

echo "Screen off: must install by itself."
adb shell input keyevent KEYCODE_SLEEP
sleep 3
adb shell cmd jobscheduler run -f "$PKG" "$JOB"
for _ in $(seq 30); do [ "$(version)" = "$new" ] && break; sleep 2; done
[ "$(version)" = "$new" ] || fail "version is still $(version), not $new"
sleep 10

[ "$(alarms)" -gt 0 ] || fail "the alarm was gone after the update"
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard || true
sleep 5
front=$(adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" | head -1 | tr -d '\r' || true)
[[ "$front" == *"$PKG/.MainActivity"* ]] || fail "home didn't come back by itself (in front: $front)"
adb shell dumpsys notification | sed -n '/Live notification listeners/,/Snoozed/p' | grep -q "$PKG" || fail "notification access didn't reconnect"
adb shell cmd jobscheduler get-job-state "$PKG" "$JOB" | grep -qiv unknown || fail "the hourly check is no longer scheduled"
echo "Updated itself from $old to $new: no prompt, home, alarm and notification access all back."
