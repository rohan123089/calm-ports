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
ask giraffe; sleep 10; see giraffe 4
if [ "$2" = page ]; then
  for i in 1 2 3 4 5 6; do adb exec-out screencap -p > /tmp/s.png; P=$(tesseract /tmp/s.png - tsv 2>/dev/null | awk -F'\t' 'tolower($12) ~ /https|\.org|\.com/ && $8>400 && $8<1900 {print int($7+$9/2), int($8+90); exit}'); [ -n "$P" ] && break; adb shell input swipe 540 1700 540 800 300; sleep 2; done
  echo "   tapping at $P"; adb shell input tap $P; sleep 9; see opened 6
fi
if [ "$2" = icon ]; then adb shell input keyevent HOME; sleep 1; adb shell monkey -p $G -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 7; see icon 4; fi
stack; adb shell input keyevent HOME; sleep 2
for w in volcano; do echo "ask $w"; ask $w; sleep 9; see $w 5; stack; adb shell input keyevent HOME; sleep 2; done
exit 0
