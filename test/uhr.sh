adb install -r -g test/wear.apk
A=de.nullhundert.app/de.nullhundert.wear.WearActivity
sleep 20
for i in 0 1 2; do adb shell am force-stop de.nullhundert.app; adb shell am start -W -n $A --ei schritt $i; sleep 5; adb shell input swipe 227 360 227 90 250; sleep 2; adb exec-out screencap -p > test/out/g$i.png; done
for i in 0 1 2 3 4; do adb shell am force-stop de.nullhundert.app; adb shell am start -W -n $A --ei schritt $i; sleep 5; adb exec-out screencap -p > test/out/w$i.png; done
adb shell am force-stop de.nullhundert.app; adb shell am start -W -n $A --ei schritt 0; sleep 5; adb shell uiautomator dump /sdcard/u.xml; adb shell cat /sdcard/u.xml > test/out/u.xml
XY=$(python3 -c "import re;s=open('test/out/u.xml').read();m=re.search(r'text=\"Ziel\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',s) or re.search(r'text=\"Goal\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',s);a=list(map(int,m.groups()));print((a[0]+a[2])//2,(a[1]+a[3])//2)")
adb shell input tap $XY; sleep 2; adb exec-out screencap -p > test/out/w5.png
adb logcat -d -s AndroidRuntime:E | tail -30 >> test/out/bau.txt
