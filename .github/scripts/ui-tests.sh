#!/usr/bin/env bash
# TRIAL ONLY: which way of ending a test avoids the 45 s stall.
set -uo pipefail
PKG=app.waynephone
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell wm size 1080x2340; adb shell wm density 450
adb shell svc power stayon true; adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton
adb shell cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME
adb logcat -G 16M
N=$PKG.NewMessagesTest
CLS="$N#messagesAndCallsTogether,$N#messagesGoAwayWhenRead,$N#missedCallHasCallBack,$N#twoMissedCallsFromOnePerson,$N#oldMessagesStayUntilHandled,$PKG.NavigationTest#homeShowsTheBasics"
for v in A B C D E; do
  adb shell cmd package set-home-activity com.google.android.apps.nexuslauncher/.NexusLauncherActivity
  adb logcat -c
  echo "=== VARIANT $v"
  timeout 420 adb shell am instrument -w -e variant $v -e class "$CLS" $PKG.test/androidx.test.runner.AndroidJUnitRunner | tail -15
  adb logcat -d -v time | grep -E "TestRunner: (started|finished|failed)|TRIAL" 
  echo "--- detail $v"
  adb logcat -d -v time | grep -E "TRIAL|TestRunner: (started|finished)|ActivityTaskManager|LifecycleMonitor|ActivityScenario|InstrumentationActivityInvoker|Background activity|wm_|START u0|Displayed" | cut -c1-260 | head -110
done
