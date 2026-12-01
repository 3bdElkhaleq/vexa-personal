#!/bin/bash
mkdir -p shots
adb install -r apk/*x86_64*.apk > shots/install.txt 2>&1
adb shell settings put global window_animation_scale 0 || true

# Mark onboarding done and set the name, so the run opens on Home.
adb root > /dev/null 2>&1 || true
sleep 2
PREFS=/data/data/com.vexa.music/shared_prefs/bitchord_settings.xml
adb shell "run-as com.vexa.music mkdir -p /data/data/com.vexa.music/shared_prefs" 2>/dev/null || true
adb shell "run-as com.vexa.music sh -c 'cat > $PREFS <<\"X\"
<?xml version=\"1.0\" encoding=\"utf-8\" standalone=\"yes\" ?>
<map>
    <boolean name=\"onboarding_complete\" value=\"true\" />
    <string name=\"listener_name\">Ahmed</string>
</map>
X'" > shots/prefs.txt 2>&1 || echo run-as-failed > shots/prefs.txt

shot() { adb exec-out screencap -p > "shots/$1.png"; }

tap_text() {  # tap center of node with text (exact), via uiautomator dump
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml > /dev/null 2>&1
  python3 - "$1" <<'PY'
import re,sys,subprocess
t=open('/tmp/ui.xml').read()
m=re.search(r'text="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % re.escape(sys.argv[1]), t)
if not m:
    m=re.search(r'content-desc="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % re.escape(sys.argv[1]), t)
if m:
    x=(int(m.group(1))+int(m.group(3)))//2; y=(int(m.group(2))+int(m.group(4)))//2
    subprocess.run(['adb','shell','input','tap',str(x),str(y)])
    print('tapped',sys.argv[1],x,y)
else:
    print('not found:',sys.argv[1])
PY
  sleep 6
}

# Dark
adb shell cmd uimode night yes
adb shell am start -n com.vexa.music/com.music.bitchord.MainActivity > shots/start.txt 2>&1
sleep 40
tap_text Wait
shot 1-dark-home
adb logcat -d -s AndroidRuntime:E > shots/crash.txt 2>&1

# Library tab
tap_text Library
shot 2-dark-library
# Settings (gear)
tap_text Settings
sleep 4
shot 3-dark-settings

# Light
adb shell cmd uimode night no
sleep 8
shot 4-light-settings
adb shell input keyevent KEYCODE_BACK
sleep 4
shot 5-light-home
tap_text Library
shot 6-light-library

adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml shots/ui-final.xml >/dev/null 2>&1
