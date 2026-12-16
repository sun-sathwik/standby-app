#!/usr/bin/env bash
# Installs the app on the emulator, walks through it, and saves screenshots + crash logs to shots/.
set -x
APK=app/build/outputs/apk/debug/app-debug.apk
PKG=com.sath.standby
mkdir -p shots
# quiet the emulator's own popups
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put global hide_error_dialogs 1
adb shell input keyevent KEYCODE_HOME
sleep 40
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS
adb logcat -c

shot() { sleep "${2:-2}"; adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1; adb exec-out screencap -p > "shots/$1.png"; }
tap() { adb shell input tap "$1" "$2"; }
swipe() { adb shell input swipe "$1" "$2" "$3" "$4" 300; }
pct() { echo $(( $1 * $2 / 1000 )); }   # pct SIZE PERMILLE

# ---- sample Google-Calendar-style events in a local calendar ----
NOW=$(date +%s000)
adb shell content insert --uri "content://com.android.calendar/calendars?caller_is_syncadapter=true\&account_name=test@local\&account_type=LOCAL" \
  --bind account_name:s:test@local --bind account_type:s:LOCAL --bind name:s:Personal \
  --bind calendar_displayName:s:Personal --bind calendar_color:i:-15435521 \
  --bind calendar_access_level:i:700 --bind ownerAccount:s:test@local --bind visible:i:1 --bind sync_events:i:1
adb shell content query --uri content://com.android.calendar/calendars --projection _id:name | tee shots/calendars.txt
CID=$(grep -o '_id=[0-9]*' shots/calendars.txt | tail -1 | cut -d= -f2)
add_event() { # title start_ms end_ms
  adb shell content insert --uri content://com.android.calendar/events \
    --bind calendar_id:i:"$CID" --bind "title:s:$1" --bind dtstart:l:"$2" --bind dtend:l:"$3" \
    --bind eventTimezone:s:Asia/Kolkata
}
H1=3600000
add_event "Polity\\ revision" $((NOW + H1)) $((NOW + 2*H1))
add_event "CFA\\ Ethics\\ mock" $((NOW + 26*H1)) $((NOW + 28*H1))
add_event "Tutoring\\ session" $((NOW + 50*H1)) $((NOW + 51*H1))

# ---- install ----
adb install -r "$APK"
adb shell pm grant $PKG android.permission.READ_CALENDAR
adb push scripts/test-prefs.xml /data/local/tmp/standby.xml
adb shell chmod 644 /data/local/tmp/standby.xml
adb shell run-as $PKG mkdir -p shared_prefs
adb shell run-as $PKG cp /data/local/tmp/standby.xml shared_prefs/standby.xml

adb shell am start -n $PKG/.MainActivity
sleep 6

# screen size in landscape
read -r A B < <(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | tr 'x' ' ')
W=$(( A > B ? A : B )); H=$(( A > B ? B : A ))
echo "screen ${W}x${H}"

shot 02_widgets 1

# left stack: swipe up -> Timer
swipe $(pct $W 250) $(pct $H 750) $(pct $W 250) $(pct $H 250)
shot 03_timer
# wheels start at 0:00:00 — tap the minutes number below the band (1 min), then Start
tap $(pct $W 257) $(pct $H 600)
shot 03b_wheel_1min 1
tap $(pct $W 400) $(pct $H 870)
shot 04_timer_running 3
TIMER_STARTED=$(date +%s)

# right stack: swipe up -> Up next
swipe $(pct $W 750) $(pct $H 750) $(pct $W 750) $(pct $H 250)
shot 05_upnext

# page swipe -> full-screen clocks
swipe $(pct $W 850) $(pct $H 500) $(pct $W 150) $(pct $H 500)
shot 06_face_analog
swipe $(pct $W 500) $(pct $H 750) $(pct $W 500) $(pct $H 250)
shot 07_face_digital
swipe $(pct $W 500) $(pct $H 750) $(pct $W 500) $(pct $H 250)
shot 08_face_solar
swipe $(pct $W 500) $(pct $H 750) $(pct $W 500) $(pct $H 250)
shot 09_face_float

# back to widgets
swipe $(pct $W 150) $(pct $H 500) $(pct $W 850) $(pct $H 500)
shot 10_back_to_widgets

# wait for the 1-minute timer to finish and ring
LEFT=$(( 68 - ($(date +%s) - TIMER_STARTED) ))
[ "$LEFT" -gt 0 ] && sleep "$LEFT"
shot 11_timer_ringing 1
tap $(( W / 2 )) $(pct $H 780)
shot 12_after_stop

# stopwatch: tap the Stopwatch tab, then Start
tap $(pct $W 343) $(pct $H 130)
shot 13_stopwatch
tap $(pct $W 352) $(pct $H 820)
shot 14_stopwatch_running 4

# settings: long-press opens the settings list
adb shell input swipe $(pct $W 500) $(pct $H 500) $(pct $W 500) $(pct $H 500) 1500
shot 15_settings 2
adb shell input keyevent KEYCODE_BACK
sleep 1

# night mode: restart the app with night mode forced on
adb shell am force-stop $PKG
adb push scripts/test-prefs-night.xml /data/local/tmp/standby.xml
adb shell chmod 644 /data/local/tmp/standby.xml
adb shell run-as $PKG cp /data/local/tmp/standby.xml shared_prefs/standby.xml
adb shell am start -n $PKG/.MainActivity
shot 16_night_mode 5

# screen saver: charging + screen off -> StandBy should start by itself
adb shell am force-stop $PKG
adb shell run-as $PKG cp /data/local/tmp/standby.xml shared_prefs/standby.xml
adb push scripts/test-prefs.xml /data/local/tmp/standby.xml
adb shell chmod 644 /data/local/tmp/standby.xml
adb shell run-as $PKG cp /data/local/tmp/standby.xml shared_prefs/standby.xml
adb shell settings put secure screensaver_enabled 1
adb shell settings put secure screensaver_components $PKG/.StandbyDream
adb shell settings put secure screensaver_activate_on_sleep 1
adb shell settings put secure screensaver_activate_on_dock 1
adb shell dumpsys battery set ac 1
adb shell dumpsys battery set status 2
adb shell input keyevent KEYCODE_HOME
sleep 2
adb shell input keyevent KEYCODE_SLEEP
sleep 6
adb root; sleep 3; adb shell cmd dreams start-dreaming > shots/dream-cmd.txt 2>&1 || true
sleep 4
adb shell dumpsys dreams | head -30 > shots/dreams.txt
shot 17_screensaver 1
adb shell input keyevent KEYCODE_WAKEUP
shot 18_after_wake 2

# crash check
adb logcat -d -b crash > shots/crash.txt
adb logcat -d | grep -E "AndroidRuntime|FATAL|$PKG|StandBy" > shots/log.txt
adb shell pidof $PKG > shots/pid.txt
echo "done"
