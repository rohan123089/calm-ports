#!/usr/bin/env bash
# Runs the tests on an emulator, then starts the app the way a phone does: as the home app, with its access switched on.
P=com.rohan.calmports.test
C=com.rohan.calmports
echo "Android $(adb shell getprop ro.build.version.release)"
adb shell settings put global hide_error_dialogs 1
adb install -r -g app/build/outputs/apk/debug/*.apk >/dev/null
adb install -r -g app/build/outputs/apk/androidTest/debug/*.apk >/dev/null
adb logcat -c
adb shell am instrument -w -r $P.test/androidx.test.runner.AndroidJUnitRunner > /tmp/tests.txt
grep -E "INSTRUMENTATION_STATUS: (stack|test)=|INSTRUMENTATION_CODE|FAILURES|^OK|Tests run|shortMsg|longMsg" /tmp/tests.txt | grep -A0 -E "stack=|FAIL|^OK|Tests run|Msg" | cut -c1-400 | sed 's/^/RESULT /'
BAD=0
grep -qE "^OK \([1-9]" /tmp/tests.txt || { BAD=1; tail -60 /tmp/tests.txt | cut -c1-300 | sed 's/^/RESULT /'; }
alive() {
  if adb logcat -d -b crash | grep -q "$P"; then echo "CRASHED: $1"; adb logcat -d -b crash | grep -E "FATAL|Process:|Exception|Error|Caused|at $C" | cut -c1-330 | sed 's/^/CRASH /' | head -60; exit 1; fi
  if [ -z "$(adb shell pidof $P)" ]; then echo "NOT RUNNING: $1"; BAD=1; fi
  echo "fine: $1"; }
adb shell settings put secure enabled_accessibility_services $P/$C.service.CalmService
adb shell settings put secure accessibility_enabled 1
adb shell cmd notification allow_listener $P/$C.notify.MessageListener
adb shell appops set $P GET_USAGE_STATS allow
adb shell am force-stop $P
adb shell am start -W -n $P/$C.MainActivity | grep -E "Status|TotalTime"; sleep 5; alive "opened with access on"
adb shell cmd notification post -S messaging --conversation Ana --message "Ana:hi, are you free?" t1 hello >/dev/null; adb shell cmd notification post -S inbox --line a --line "{b}" t2 "Mail [3]" >/dev/null; sleep 3; alive "notifications"
adb shell pm enable $P/$C.HomeAlias >/dev/null; adb shell cmd package set-home-activity $P/$C.HomeAlias >/dev/null; adb shell input keyevent HOME; sleep 4; alive "as the home app"
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 4; alive "turned sideways"; adb shell settings put system user_rotation 0; sleep 3
adb shell am kill $P; adb shell input keyevent SLEEP; sleep 2; adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; adb shell input keyevent HOME; sleep 5; alive "after sleeping"
adb shell am force-stop $P; adb shell input keyevent HOME; sleep 6; alive "starting again"
[ $BAD = 0 ] && echo "ALL FINE"
exit $BAD
