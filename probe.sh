G=com.google.android.googlequicksearchbox
adb shell dumpsys package $G | grep -m1 versionName
adb shell cmd package query-activities --brief -a android.intent.action.WEB_SEARCH
top() { adb shell dumpsys activity activities | grep -m1 -E 'ResumedActivity' ; adb shell dumpsys activity activities | grep -E "$G" | grep -E 'Task\{|Hist|Intent' | cut -c1-220 | head -8; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | grep -oE 'text="[^"]+"' | head -12 | tr '\n' ' '; echo; }
ask() { echo "== $1 flags $2"; adb shell am start -W -a android.intent.action.WEB_SEARCH -p $G -f $2 --es query "$1"; sleep 12; top; adb shell input keyevent HOME; sleep 2; }
echo "##### as now"; ask alphaone 0x10000000; ask betatwo 0x10000000; ask gammathree 0x10000000
echo "##### fixed"; ask deltafour 0x10008000; ask epsilonfive 0x10008000
echo "##### drive"; adb shell cmd package query-activities --brief -a android.intent.action.SEARCH | grep -i docs
exit 0
