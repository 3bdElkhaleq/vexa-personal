#!/bin/bash
mkdir -p shots
adb install -r apk/*.apk > shots/install.txt 2>&1
adb shell settings put global window_animation_scale 0 || true
adb shell cmd uimode night yes
adb shell am start -n com.vexa.music/com.music.bitchord.MainActivity > shots/start.txt 2>&1
sleep 40
adb exec-out screencap -p > shots/1-dark-first.png
adb logcat -d -s AndroidRuntime:E > shots/crash.txt 2>&1
adb shell cmd uimode night no
sleep 8
adb exec-out screencap -p > shots/2-light-first.png
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml shots/ui1.xml >/dev/null 2>&1
