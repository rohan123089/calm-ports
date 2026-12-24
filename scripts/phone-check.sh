#!/usr/bin/env bash
# Starts the whole app on an emulator, with a calendar in it and its permissions on, and walks through every page.
# Fails if it crashes, stops answering, or a page doesn't come up.
P=com.rohan.calmports.test
C=com.rohan.calmports
BAD=0
adb install -r -g app/build/outputs/apk/debug/*.apk
Q="caller_is_syncadapter=true&account_name=Phone&account_type=LOCAL"
adb shell "content insert --uri 'content://com.android.calendar/calendars?$Q' --bind account_name:s:Phone --bind account_type:s:LOCAL --bind name:s:Mine --bind calendar_displayName:s:Mine --bind calendar_color:i:-6299161 --bind calendar_access_level:i:700 --bind ownerAccount:s:Phone --bind visible:i:1 --bind sync_events:i:1"
sleep 2
ID=$(adb shell "content query --uri content://com.android.calendar/calendars --projection _id" | grep -oE '_id=[0-9]+' | tail -1 | cut -d= -f2)
echo "calendar id: $ID"
NOW=$(date +%s)
for h in -26 -3 1 2 27 50; do
  S=$(( (NOW + h * 3600) * 1000 ))
  adb shell "content insert --uri content://com.android.calendar/events --bind calendar_id:i:$ID --bind title:s:Event$h --bind dtstart:l:$S --bind dtend:l:$((S + 5400000)) --bind eventTimezone:s:UTC --bind eventLocation:s:Somewhere --bind description:s:https://example.org/x" 2>&1 | head -3
done
D=$(( NOW / 86400 * 86400000 ))
adb shell "content insert --uri content://com.android.calendar/events --bind calendar_id:i:$ID --bind title:s:Allday --bind dtstart:l:$D --bind dtend:l:$((D + 259200000)) --bind allDay:i:1 --bind eventTimezone:s:UTC" 2>&1 | head -3
adb shell "run-as $P sh -c 'mkdir -p shared_prefs; echo \"<?xml version=\\\"1.0\\\" encoding=\\\"utf-8\\\" standalone=\\\"yes\\\" ?><map><boolean name=\\\"setup_done\\\" value=\\\"true\\\" /></map>\" > shared_prefs/calm_home.xml'"
adb shell settings put secure enabled_accessibility_services $P/$C.service.CalmService
adb shell settings put secure accessibility_enabled 1
adb shell cmd notification allow_listener $P/$C.notify.MessageListener
adb shell appops set $P GET_USAGE_STATS allow
echo "Android $(adb shell getprop ro.build.version.release)"
adb logcat -c

shot() { adb exec-out screencap -p > /tmp/s.png
  python3 -c "
from PIL import Image
i=Image.open('/tmp/s.png').convert('RGB'); i.resize((432,432*i.height//i.width)).save('/tmp/s.jpg',quality=70)" 2>/dev/null || cp /tmp/s.png /tmp/s.jpg
  echo "SHOT $1"; base64 -w 4000 /tmp/s.jpg | sed 's/^/B64 /'; }
alive() { # says so and stops at the first crash
  if adb logcat -d -b crash | grep -q "$P"; then
    echo "CRASHED at: $1"
    adb logcat -d -b crash | grep -E "FATAL|Process:|Exception|Error|Caused|at $C" | cut -c1-330 | sed 's/^/CRASH /' | head -60
    shot crashed; exit 1
  fi
  if adb logcat -d | grep -q "ANR in $P"; then echo "NOT ANSWERING at: $1"; adb logcat -d | grep -A12 "ANR in $P" | head -20; exit 1; fi; }
look() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | tr '>' '\n'; }
find_() { grep -m1 -E "(text|content-desc)=\"$1" | sed 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/'; }
see() { # waits for words to be on screen
  for _ in $(seq 8); do
    alive "$1"; X=$(look)
    if echo "$X" | grep -q "isn't responding"; then B=$(echo "$X" | find_ Wait); set -- "$1" $B; adb shell input tap $(( ($2 + $4) / 2 )) $(( ($3 + $5) / 2 )); shift 4 2>/dev/null; sleep 2; continue; fi
    B=$(echo "$X" | find_ "$1"); [ -n "$B" ] && return 0; sleep 1
  done
  echo "NEVER SAW: $1"; BAD=1; shot "missing-$(echo "$1" | tr -dc A-Za-z0-9)"; return 1; }
tap() { see "$1" || return 1; set -- $B; adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 )); sleep 1; }
swipe() { adb shell input swipe "$1" 1300 "$2" 1300 250; sleep 2; }

adb shell am start -W -n $P/$C.MainActivity | grep -E "Status|TotalTime"
see Memo; shot home
tap Memo; sleep 1; alive memo; shot memo; adb shell input keyevent BACK; sleep 1; adb shell input keyevent BACK; sleep 1
see Capture; swipe 150 950; see "Inbox"; shot inbox; swipe 950 150
see Capture; tap Apps; sleep 2; alive search; shot apps; adb shell input text ev; sleep 2; alive "searching"; shot searching
adb shell input keyevent BACK; sleep 1; adb shell input keyevent BACK; sleep 1; adb shell am start -W -n $P/$C.MainActivity >/dev/null
see Capture; swipe 950 150; see "Calendar"; shot list
if [ -z "$OLD" ]; then
  tap "Event1"; see "Open in"; shot event; adb shell input keyevent BACK; sleep 1
  tap "Week"; see "Calendar, "; shot week
  for _ in 1 2 3; do swipe 950 250; done; alive "swiping weeks"; swipe 250 950; shot weeks
  tap "Today"; tap "Day"; shot day
  for _ in 1 2 3; do adb shell input swipe 500 1700 500 700 80; adb shell input swipe 500 700 500 1700 80; done; alive scrolling
  adb shell input tap 700 1500; sleep 0.1; adb shell input tap 700 1500; sleep 1; alive "double tap"; shot zoomed
  tap "3 days"; shot threedays
  tap "Calendar settings"; see "Kula"; shot settings
  tap "Mine"; sleep 1; tap "Mine"; adb shell input keyevent BACK; sleep 1
  tap "List"; see "Event2"
fi
adb shell cmd notification post -S messaging --conversation Ana --message "Ana:hi, are you free?" t1 hello >/dev/null; sleep 2; alive notification
adb shell cmd package set-home-activity $P/$C.HomeAlias >/dev/null; adb shell input keyevent HOME; sleep 3; alive "as home app"; shot ashome
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 3; alive turned; shot turned; adb shell settings put system user_rotation 0; sleep 2
adb shell am force-stop $P; adb shell input keyevent HOME; sleep 4; alive "starting again"; shot again
if adb shell pidof $P >/dev/null; then echo "Still running"; else echo "Not running"; BAD=1; fi
[ $BAD = 0 ] && echo "WALKTHROUGH PASSED"
exit $BAD
