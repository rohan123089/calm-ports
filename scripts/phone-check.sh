#!/usr/bin/env bash
# Starts the whole app on an emulator with a calendar in it and fails if it crashes anywhere.
P=com.rohan.calmports.test
A=com.rohan.calmports.MainActivity
adb install -r -g app/build/outputs/apk/debug/*.apk
ID=0
Q="caller_is_syncadapter=true&account_name=me@example.org&account_type=com.google"
adb shell "content insert --uri 'content://com.android.calendar/calendars?$Q' --bind account_name:s:me@example.org --bind account_type:s:com.google --bind name:s:Mine --bind calendar_displayName:s:Mine --bind calendar_color:i:-6299161 --bind calendar_access_level:i:700 --bind ownerAccount:s:me@example.org --bind visible:i:1 --bind sync_events:i:1"
ID=$(adb shell content query --uri content://com.android.calendar/calendars --projection _id | tail -1 | sed 's/.*_id=//' | tr -d '\r')
NOW=$(date +%s)
for h in -26 -3 1 2 27 50; do
  S=$(( (NOW + h * 3600) * 1000 ))
  adb shell "content insert --uri content://com.android.calendar/events --bind calendar_id:i:$ID --bind title:s:Event$h --bind dtstart:l:$S --bind dtend:l:$((S + 5400000)) --bind eventTimezone:s:UTC --bind eventLocation:s:Somewhere"
done
D=$(( NOW / 86400 * 86400000 ))
adb shell "content insert --uri content://com.android.calendar/events --bind calendar_id:i:$ID --bind title:s:Allday --bind dtstart:l:$D --bind dtend:l:$((D + 259200000)) --bind allDay:i:1 --bind eventTimezone:s:UTC"
adb shell "run-as $P sh -c 'mkdir -p shared_prefs; echo \"<?xml version=\\\"1.0\\\" encoding=\\\"utf-8\\\" standalone=\\\"yes\\\" ?><map><boolean name=\\\"setup_done\\\" value=\\\"true\\\" /></map>\" > shared_prefs/calm_home.xml'"
adb shell settings put secure enabled_accessibility_services $P/com.rohan.calmports.service.CalmService
adb shell settings put secure accessibility_enabled 1
adb shell cmd notification allow_listener $P/com.rohan.calmports.notify.MessageListener
adb shell appops set $P GET_USAGE_STATS allow
adb shell getprop ro.build.version.release
adb logcat -c
shot() { sleep "${2:-3}"; adb exec-out screencap -p > /tmp/s.png; python3 -c "
from PIL import Image; Image.open('/tmp/s.png').convert('RGB').resize((432,int(432*Image.open('/tmp/s.png').height/Image.open('/tmp/s.png').width))).save('/tmp/s.jpg',quality=70)" 2>/dev/null || cp /tmp/s.png /tmp/s.jpg
  echo "SHOT $1"; base64 -w 4000 /tmp/s.jpg | sed 's/^/B64 /'; }
tap() { # taps the first thing with these words
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
  B=$(adb shell cat /sdcard/u.xml | tr '>' '\n' | grep -m1 "text=\"$1\"" | sed 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/')
  if [ -z "$B" ]; then echo "MISSING $1"; return; fi
  set -- $B; adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 )); }
adb shell am start -W -n $P/$A
shot home 6
adb shell input swipe 900 1200 150 1200 200; shot list
tap "Event1"; shot event
adb shell input keyevent BACK; sleep 1
tap "Week"; shot week
adb shell input swipe 900 1500 300 1500 200; shot nextweek
tap "Today"; tap "Day"; shot day
tap "3 days"; shot threedays
tap "Calendar settings"; shot settings
adb shell input keyevent BACK; shot back
adb shell cmd package set-home-activity $P/$A; adb shell input keyevent HOME; shot ashome
adb shell cmd notification post -S messaging --conversation Ana --message "Ana:hi, are you free?" t1 hello; shot notified 4
adb logcat -d -b crash | grep -E 'FATAL|Process:|Exception|Error|Caused|com.rohan' | cut -c1-330 | sed 's/^/CRASH /' | head -60
adb logcat -d | grep -E "ANR in|FATAL|VerifyError" | head
if adb logcat -d -b crash | grep -q "calmports"; then echo "The app crashed"; exit 1; fi
if adb shell pidof $P >/dev/null; then echo "Still running"; else echo "Not running"; exit 1; fi
