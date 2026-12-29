P=com.rohan.calmports.test
adb install -r -g src/app/build/outputs/apk/debug/*.apk
adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell am start -W -n $P/com.rohan.calmports.MainActivity; sleep 8
adb shell input tap 945 211; sleep 3; adb shell input swipe 540 1700 540 900 150; sleep 5; adb shell input swipe 540 600 540 1100 150; sleep 3
adb shell screenrecord --bit-rate 3000000 --time-limit 14 /sdcard/a.mp4 & sleep 2
for i in 1 2 3; do adb shell input swipe 540 1700 540 900 150; sleep 2; adb shell input swipe 540 600 540 1100 150; sleep 1.5; done
wait; sleep 1; adb pull /sdcard/a.mp4 a.mp4; adb exec-out screencap -p > h.png
tar cz a.mp4 h.png | base64 -w 4000 | sed 's/^/PIC:/'
