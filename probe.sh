G=com.google.android.googlequicksearchbox; M=$1; W=android.intent.action.WEB_SEARCH
ask() { case $M in
 now) adb shell am start -a $W -p $G -f 0x10000000 --es query "$1";;
 cleared) adb shell am start -a $W -p $G -f 0x10008000 --es query "$1";;
 ident) adb shell am start -a $W -p $G -i "calm-$1" -f 0x10000000 --es query "$1";;
 esac 2>&1 | tail -1; }
see() { adb exec-out screencap -p > /tmp/s.png; tesseract /tmp/s.png - 2>/dev/null | grep -v '^\s*$' | head -${2:-5} | cut -c1-70 | sed "s/^/   [$1] SCREEN /"; }
stack() { adb shell dumpsys activity activities | grep -E "Hist +#.*quicksearch|Hist +#.*(chrome|Custom)" | sed 's/.*u0 //' | sort -u | head -6 | sed 's/^/   STACK /'; }
tapword() { tesseract /tmp/s.png - tsv 2>/dev/null | awk -F'\t' -v w="$1" 'tolower($12) ~ w && $8>500 {print int($7+$9/2), int($8+$10/2); exit}'; }
adb shell dumpsys package $G | grep -m1 versionName
echo "warm"; adb shell am start -a $W -p $G -f 0x10000000 --es query warmup >/dev/null; sleep 20; see warm 3
adb shell input keyevent HOME; sleep 1; adb shell am force-stop $G; sleep 2
ask giraffe; sleep 10; see giraffe 4
if [ "$2" = page ]; then
  for i in 1 2 3 4; do adb shell input swipe 540 1700 540 900 300; sleep 2; adb exec-out screencap -p > /tmp/s.png; P=$(tapword 'wikipedia|britannica|national'); [ -n "$P" ] && break; done
  echo "   tapping at $P"; adb shell input tap $P; sleep 9; see opened 5
fi
if [ "$2" = icon ]; then adb shell am force-stop $G; sleep 1; adb shell monkey -p $G -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 9; see icon 4; fi
stack; adb shell input keyevent HOME; sleep 2
for w in volcano trombone; do echo "ask $w"; ask $w; sleep 9; see $w 5; stack; adb shell input keyevent HOME; sleep 2; done
exit 0
