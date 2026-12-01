#!/bin/bash
mkdir -p shots
adb install -r apk/*x86_64*.apk > shots/install.txt 2>&1
adb shell settings put global window_animation_scale 0 || true
adb shell settings put global animator_duration_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true

shot() { adb exec-out screencap -p > "shots/$1.png"; }

node_bounds() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml > /dev/null 2>&1
  python3 - "$1" <<'PY'
import re,sys
try: t=open('/tmp/ui.xml').read()
except: sys.exit(1)
for attr in ('text','content-desc'):
    m=re.search(r'%s="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % (attr, re.escape(sys.argv[1])), t)
    if m:
        print((int(m.group(1))+int(m.group(3)))//2, (int(m.group(2))+int(m.group(4)))//2)
        sys.exit(0)
sys.exit(1)
PY
}

tap_text() {
  xy=$(node_bounds "$1") && adb shell input tap $xy && echo "tapped $1 $xy" >> shots/taps.txt || echo "not found: $1" >> shots/taps.txt
  sleep 3
}

has_text() { node_bounds "$1" > /dev/null 2>&1; }

# Root, then a first launch so the app's data dir exists with its own owner.
adb root > /dev/null 2>&1 || true
sleep 3
adb shell am start -n com.vexa.music/com.music.bitchord.MainActivity > shots/start1.txt 2>&1
sleep 25
adb shell am force-stop com.vexa.music
sleep 3

# Skip onboarding on the next launch. Ownership back to the app, not root.
UIDN=$(adb shell stat -c %u /data/data/com.vexa.music | tr -d '\r')
echo "app uid: $UIDN" > shots/prefs.txt
printf '%s' '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><boolean name="onboarding_complete" value="true" /></map>' > /tmp/prefs.xml
adb push /tmp/prefs.xml /data/data/com.vexa.music/shared_prefs/bitchord_settings.xml >> shots/prefs.txt 2>&1
adb shell chown $UIDN:$UIDN /data/data/com.vexa.music/shared_prefs/bitchord_settings.xml >> shots/prefs.txt 2>&1
adb shell chmod 660 /data/data/com.vexa.music/shared_prefs/bitchord_settings.xml >> shots/prefs.txt 2>&1

# Relaunch dark
adb shell cmd uimode night yes
adb shell am start -n com.vexa.music/com.music.bitchord.MainActivity > shots/start.txt 2>&1

for i in $(seq 1 10); do
  sleep 15
  if has_text "Wait"; then tap_text "Wait"; continue; fi
  if has_text "Close app"; then tap_text "Wait"; continue; fi
  if has_text "Your name"; then
    xy=$(node_bounds "Your name") && adb shell input tap $xy && sleep 2
    adb shell input text "Ahmed" && sleep 2
    tap_text "Next"; continue
  fi
  if has_text "Skip sign in"; then tap_text "Skip sign in"; continue; fi
  if has_text "Listen Now"; then break; fi
  if has_text "Good evening"; then break; fi
  if has_text "Good morning"; then break; fi
  if has_text "Good afternoon"; then break; fi
done
sleep 10
shot 1-dark-home
adb logcat -d -s AndroidRuntime:E > shots/crash.txt 2>&1

tap_text Library
shot 2-dark-library
tap_text Settings
sleep 4
shot 3-dark-settings

adb shell cmd uimode night no
sleep 8
shot 4-light-settings
adb shell input keyevent KEYCODE_BACK
sleep 4
shot 5-light-home
tap_text Library
shot 6-light-library

adb logcat -d > shots/logcat.txt 2>&1
adb pull /data/anr/traces.txt shots/traces.txt > /dev/null 2>&1 || true
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml shots/ui-final.xml >/dev/null 2>&1
