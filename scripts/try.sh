G=com.google.android.googlequicksearchbox
adb shell dumpsys package $G | grep -m1 versionName
echo "RESOLVE web"; adb shell cmd package query-activities --brief -a android.intent.action.WEB_SEARCH -p $G
echo "RESOLVE url"; adb shell cmd package query-activities --brief -a android.intent.action.VIEW -d "https://www.google.com/search?q=x" -p $G
look() { sleep 9; echo "SHOWN $1"; adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|ResumedActivity'; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | grep -oE '(text|content-desc)="[^"]+"' | sort -u | head -25 | tr '\n' '|'; echo; adb logcat -d -s ActivityTaskManager:I | grep START | tail -4; adb logcat -c; }
web() { adb shell "am start -a android.intent.action.WEB_SEARCH -p $G --es query '$1' $2"; }
url() { adb shell "am start -a android.intent.action.VIEW -d 'https://www.google.com/search?q=$1' -p $G"; }
home() { adb shell input keyevent HOME; sleep 2; }
adb shell monkey -p $G -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; look "google opened by hand"; home
web "zebra one"; look "A1 plain web"; home
web "zebra two"; look "A2 plain web again"; home
web "zebra three" --activity-clear-task; look "B1 web + clear task"; home
web "zebra four" --activity-clear-task; look "B2 web + clear task again"; home
web "zebra five" "-i five"; look "C1 web + own id"; home
web "zebra six" "-i six"; look "C2 web + own id again"; home
url "zebra+seven"; look "D1 address"; home
url "zebra+eight"; look "D2 address again"; home
adb shell am force-stop $G; sleep 2
url "zebra+nine"; look "D3 address, google closed"; home
adb shell am force-stop $G; sleep 2
web "zebra ten" --activity-clear-task; look "B3 clear task, google closed"
true
