G=com.google.android.googlequicksearchbox
adb shell settings put global window_animation_scale 0
adb shell cmd package dump $G | grep -A12 -E 'core.google.GoogleSearch|searchnow.SearchNowActivity' | head -30
N=0
see() { N=$((N+1)); adb exec-out screencap -p > /tmp/s$N.png; tesseract /tmp/s$N.png - 2>/dev/null | grep -v '^\s*$' | head -9 | sed 's/^/   SCREEN /'; adb shell dumpsys activity activities | grep -E 'topResumedActivity|\* Task\{.*quicksearch' | head -4; }
web() { echo "== WEB $1 $2"; adb shell am start -a android.intent.action.WEB_SEARCH -p $G -f $2 --es query "$1" | tail -2; sleep 14; see; adb shell input keyevent HOME; sleep 2; }
url() { echo "== URL $1 $2"; adb shell am start -a android.intent.action.VIEW -d "https://www.google.com/search?q=$1" -p $G -f $2 | tail -2; sleep 14; see; adb shell input keyevent HOME; sleep 2; }
echo "##### first run"; web warmup 0x10000000; adb shell am force-stop $G
echo "##### as now"; web giraffe 0x10000000; web volcano 0x10000000; web trombone 0x10000000
adb shell am force-stop $G
echo "##### cleared"; web penguin 0x10008000; web lighthouse 0x10008000; web saxophone 0x10008000
echo "##### url"; url bicycle 0x10000000; url mushroom 0x10000000
exit 0
