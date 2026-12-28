G=com.google.android.googlequicksearchbox
adb shell dumpsys package $G | grep -m1 versionName
echo "RESOLVE web"; adb shell cmd package query-activities --brief -a android.intent.action.WEB_SEARCH -p $G
echo "RESOLVE url"; adb shell cmd package query-activities --brief -a android.intent.action.VIEW -d "https://www.google.com/search?q=x" -p $G
look() { sleep ${2:-10}; echo "SHOWN $1"; adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|ResumedActivity'; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | grep -oE '(text|content-desc)="[^"]+"' | sort -u | head -400 | tr '\n' '|' | cut -c1-20000; echo; adb logcat -d -s ActivityTaskManager:I | grep START | tail -4; adb logcat -c; }
web() { adb shell "am start -a android.intent.action.WEB_SEARCH -p $G --es query '$1' $2"; }
url() { adb shell "am start -a android.intent.action.VIEW -d 'https://www.google.com/search?q=$1' -p $G"; }
home() { adb shell input keyevent HOME; sleep 2; }

fresh() { adb shell am force-stop $G; sleep 2; }
adb shell monkey -p $G -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; look warm; home; web "warm up" "-i w"; look warm2; home

for r in 1 2; do
 fresh; web "lemon c$r" "-i c$r"; look "ID r$r cold 40s c$r" 40; home
 fresh; web "lemon f$r" --activity-clear-task; look "CLEAR r$r cold 40s f$r" 40; home
 web "lemon g$r" --activity-clear-task; look "CLEAR r$r warm 40s g$r" 40; home
 web "lemon d$r" "-i d$r"; look "ID r$r after clear d$r"; home
done
true
