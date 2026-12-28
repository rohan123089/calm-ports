G=com.google.android.googlequicksearchbox; M=$1; W=android.intent.action.WEB_SEARCH
ask() { case $M in
 now) adb shell am start -a $W -p $G -f 0x10000000 --es query "$1";;
 cleared) adb shell am start -a $W -p $G -f 0x10008000 --es query "$1";;
 url) adb shell am start -a android.intent.action.VIEW -d "https://www.google.com/search?q=$1" -p $G -f 0x10000000;;
 esac 2>&1 | tail -2; }
see() { adb exec-out screencap -p > /tmp/s.png; tesseract /tmp/s.png - 2>/dev/null | grep -v '^\s*$' | head -6 | sed "s/^/   $1 SCREEN /"; }
ask giraffe; sleep 9; see giraffe
[ "$2" = home ] && adb shell input keyevent HOME && sleep 1
for w in volcano trombone; do ask $w; sleep 5; see $w; sleep 3; see $w; [ "$2" = home ] && adb shell input keyevent HOME && sleep 1; done
adb shell dumpsys activity activities | grep -E "Hist .*quicksearch|Task\{.*quicksearch" | sort -u | head
exit 0
