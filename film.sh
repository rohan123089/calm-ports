P=com.rohan.calmports.test
adb install -r -g src/app/build/outputs/apk/debug/*.apk
adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell am start -W -n $P/com.rohan.calmports.MainActivity; sleep 12
adb shell input tap 945 211; sleep 6
adb shell input swipe 540 1900 540 1000 200; sleep 8; adb shell dumpsys input_method | grep -m3 -E "mInputShown|mCurMethodId|mImeWindowVis"; adb exec-out screencap -p > k.png
adb shell input swipe 540 950 540 1450 200; sleep 5; adb exec-out screencap -p > h.png
(adb shell screenrecord --size 540x1200 --bit-rate 4000000 --time-limit 22 /sdcard/a.mp4) & sleep 3
adb shell "for i in 1 2 3 4; do input swipe 540 1900 540 1000 200; sleep 2.5; input swipe 540 950 540 1450 200; sleep 2; done"
wait; sleep 1; adb pull /sdcard/a.mp4 a.mp4
tar cz a.mp4 h.png k.png | base64 -w 4000 | sed 's/^/PIC:/'
