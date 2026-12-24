#!/bin/bash
mkdir -p shots
# The release build is the one worth judging: R8, non-debuggable. Fall back to
# the debug APK only when the release one did not build.
REL=$(ls apk/*x86_64*release*.apk 2>/dev/null | head -1)
if [ -n "$REL" ]; then
  adb install -r "$REL" > shots/install.txt 2>&1
else
  adb install -r apk/*x86_64*debug*.apk > shots/install.txt 2>&1
fi

# A real track for the player shots, and the storage grant to see it.
ffmpeg -y -f lavfi -i "sine=frequency=440:duration=45" -metadata title="Neon Nights" -metadata artist="Aya Mariam" -metadata album="Daily Mix 01" /tmp/neon.mp3 > /dev/null 2>&1
adb push /tmp/neon.mp3 /sdcard/Music/neon.mp3 > /dev/null 2>&1
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Music/neon.mp3 > /dev/null 2>&1
adb shell pm grant com.vexa.music android.permission.READ_MEDIA_AUDIO > /dev/null 2>&1 || true
adb shell settings put global window_animation_scale 0 || true
adb shell settings put global animator_duration_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true

shot() { adb exec-out screencap -p > "shots/$1.png"; }

node_bounds() {
  timeout 40 adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  timeout 20 adb pull /sdcard/ui.xml /tmp/ui.xml > /dev/null 2>&1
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
# No crash/ANR dialogs: this emulator is slow enough that the system's own
# "isn't responding" panel would otherwise sit over every screenshot.
adb shell settings put global hide_error_dialogs 1 > /dev/null 2>&1 || true
adb shell am start -n com.vexa.music/com.music.bitchord.MainActivity > shots/start1.txt 2>&1
sleep 40
adb shell am force-stop com.vexa.music
sleep 3

# Skip onboarding on the next launch. Ownership back to the app, not root.
UIDN=$(adb shell stat -c %u /data/data/com.vexa.music | tr -d '\r')
echo "app uid: $UIDN" > shots/prefs.txt
# Onboarding skipped, and the expensive look turned down: this emulator
# renders on the CPU, and the blur stack alone is enough to ANR the app
# before its first frame. The screens being shot are rows and text.
printf '%s' '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><boolean name="onboarding_complete" value="true" /><boolean name="reduce_animation" value="true" /><boolean name="reduce_dynamic_blur" value="true" /><boolean name="disable_blend_effects" value="true" /><boolean name="liquid_glass" value="false" /><boolean name="progressive_blur" value="false" /><boolean name="animated_canvas" value="false" /></map>' > /tmp/prefs.xml
adb push /tmp/prefs.xml /data/data/com.vexa.music/shared_prefs/bitchord_settings.xml >> shots/prefs.txt 2>&1
adb shell chown $UIDN:$UIDN /data/data/com.vexa.music/shared_prefs/bitchord_settings.xml >> shots/prefs.txt 2>&1
adb shell chmod 660 /data/data/com.vexa.music/shared_prefs/bitchord_settings.xml >> shots/prefs.txt 2>&1

# Relaunch dark
adb shell cmd uimode night yes
adb shell am start -n com.vexa.music/com.music.bitchord.MainActivity > shots/start.txt 2>&1

for i in $(seq 1 10); do
  sleep 15
  if has_text "Remind Me Later"; then tap_text "Remind Me Later"; continue; fi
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
adb shell input tap 975 137; echo "tapped avatar" >> shots/taps.txt
sleep 5
shot 3-dark-settings
# The screen he says closes the app: the crash buffer is what names the
# exception, if there is one.
adb logcat -b crash -d > shots/crash-settings.txt 2>&1

# Scroll Settings down to the Glass look controls.
for i in 1 2 3 4 5; do
  has_text "Blur strength" && break
  adb shell input swipe 540 1800 540 700 > /dev/null 2>&1
  sleep 2
done
shot 3b-dark-glass-ctl

adb shell cmd uimode night no
sleep 8
shot 4-light-settings
has_text "Blur strength" || { for i in 1 2 3 4 5; do
  has_text "Blur strength" && break
  adb shell input swipe 540 1800 540 700 > /dev/null 2>&1
  sleep 2
done; }
shot 4b-light-glass-ctl
adb shell input keyevent KEYCODE_BACK
sleep 4
shot 5-light-home
tap_text Library
shot 6-light-library

# The player: Local music -> the pushed track -> tap it, then the mini player.
tap_text "Local Music"
sleep 6
tap_text "Neon Nights"
sleep 8
tap_text "Neon Nights"
sleep 6
shot 7-light-player
adb shell cmd uimode night yes
sleep 6
shot 8-dark-player
adb logcat -d -s AndroidRuntime:E > shots/crash2.txt 2>&1

# The controls added on this branch: search inside the queue, and the
# playback-speed picker in the player's own menu.
tap_text "Up next"
shot 9-dark-queue
tap_text "Search the queue"
adb shell input text "Neon" > /dev/null 2>&1
sleep 3
shot 10-dark-queue-search
adb shell input keyevent KEYCODE_BACK
sleep 2
adb shell input keyevent KEYCODE_BACK
sleep 3
tap_text "More"
shot 11-dark-song-menu
tap_text "Playback speed"
shot 12-dark-playback-speed
tap_text "1.25"
shot 13-dark-playback-speed-set

adb logcat -d > shots/logcat.txt 2>&1
adb logcat -b crash -d > shots/crash-buffer.txt 2>&1
adb shell dumpsys dropbox --print data_app_crash > shots/dropbox-crash.txt 2>&1 || true
adb shell dumpsys dropbox --print data_app_anr > shots/dropbox-anr.txt 2>&1 || true
adb shell dumpsys meminfo com.vexa.music > shots/meminfo.txt 2>&1 || true
adb pull /data/anr/traces.txt shots/traces.txt > /dev/null 2>&1 || true
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml shots/ui-final.xml >/dev/null 2>&1
