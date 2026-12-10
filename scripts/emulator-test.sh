#!/usr/bin/env bash
# Installs Aura on the emulator, adds songs every way a person can, walks through the screens and saves screenshots.
set -x
APK=app/build/outputs/apk/debug/app-debug.apk
PKG=com.sath.aura
A="$PKG/.MainActivity"
mkdir -p shots
adb shell settings put global hide_error_dialogs 1
sleep 30
adb logcat -c

shot() { sleep "${2:-2}"; adb exec-out screencap -p > "shots/$1.png"; }
go() { adb shell am start -n $A "$@" > /dev/null; }

adb install -r "$APK"
adb shell pm grant $PKG android.permission.READ_MEDIA_AUDIO
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb shell wm size > shots/screen.txt; adb shell wm density >> shots/screen.txt

go
shot 01_empty_home 5

# 1) upload: open two song files with Aura
adb shell mkdir -p /sdcard/Music/Aura
for f in "Monsoon Letter" "Paper Lanterns"; do
  adb push "songs/$f.mp3" "/sdcard/Music/Aura/$f.mp3"
done
for f in "Monsoon%20Letter" "Paper%20Lanterns"; do
  adb shell am start -a android.intent.action.VIEW -d "file:///sdcard/Music/Aura/$f.mp3" -t audio/mpeg -n $A
  sleep 3
done
shot 02_after_upload 2

# 2) download: share links to Aura (the runner serves the songs on port 8000)
adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'Listen http://10.0.2.2:8000/Night%20Drive.mp3'" -n $A
shot 03_downloading 1
sleep 4
adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "http://10.0.2.2:8000/Glass%20Rain.mp3" -n $A
adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "http://10.0.2.2:8000/not-a-song.html" -n $A
shot 04_downloads_done 6

# 3) scan the phone for the rest
for f in "Low Orbit" "Slow Tide"; do adb push "songs/$f.mp3" "/sdcard/Music/$f.mp3"; done
adb shell content call --uri content://media/external/audio/media --method scan_volume --arg external_primary > /dev/null 2>&1 || true
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file:///sdcard/Music/Low%20Orbit.mp3" > /dev/null
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file:///sdcard/Music/Slow%20Tide.mp3" > /dev/null
sleep 5
go --es sheet scan
sleep 4

# lyrics for "Glass Rain"
adb shell run-as $PKG cat files/library.json > shots/library.json
ID=$(python3 -c "import json;d=json.load(open('shots/library.json'));print([s['id'] for s in d['songs'] if s['t']=='Glass Rain'][0])")
adb push songs/glass-rain.lrc /data/local/tmp/l.lrc
adb shell chmod 644 /data/local/tmp/l.lrc
adb shell run-as $PKG cp /data/local/tmp/l.lrc "files/lyrics/$ID.lrc"

go --ei tab 0
shot 05_home 3

# play everything; tap a song row to check touch works
go --es play added
shot 06_playing_mini 3
adb shell input tap 540 2030
shot 07_now_playing 3
adb shell input swipe 540 1900 540 700 400
shot 08_np_scrolled 2
go --ei tab 0
go --es play "'album:Neon Hours'"
adb shell input keyevent KEYCODE_MEDIA_NEXT
sleep 2
go --ez nowPlaying true
sleep 2
adb shell input swipe 540 1900 540 700 400
shot 09_np_lyrics_card 2
go --es sheet lyrics
shot 10_lyrics_full 5
adb shell input keyevent KEYCODE_BACK
go --es sheet queue
shot 11_queue 2
adb shell input keyevent KEYCODE_BACK
go --ei tab 1
shot 12_search 2
go --es q "tara"
shot 13_search_results 2
go --ei tab 2
shot 14_library 2
go --ei tab 3
shot 15_downloads 2
go --ei tab 0
go --es open "liked"
shot 16_liked_empty 2
go --ei tab 2
go --es open "'artist:Kite Theory'"
shot 17_artist 2
go --es sheet song
shot 18_song_menu 2
adb shell input keyevent KEYCODE_BACK
go --es sheet settings
shot 19_settings 2
adb shell input keyevent KEYCODE_BACK
go --ei tab 0
go --es open "'mix:Lumen Coast'"
shot 20_mix 2
go --es sheet widgets
shot 21a_widgets 3
adb shell input swipe 540 1900 540 600 400
shot 21b_widgets_more 2
adb shell input keyevent KEYCODE_BACK
# ---- classic theme
go --ei tab 0
go --es theme classic
shot 22_classic_home 4
go --ez nowPlaying true
shot 23_classic_player 3
go --ei tab 2
shot 24_classic_library 2
go --es sheet settings
shot 25_classic_settings 2
adb shell input keyevent KEYCODE_BACK
go --es sheet widgets
shot 26_classic_widgets 3
adb shell input keyevent KEYCODE_BACK
go --es theme glass
adb shell cmd statusbar expand-notifications
shot 21_notification 2
adb shell cmd statusbar collapse
# background: home screen, music keeps going
adb shell input keyevent KEYCODE_HOME
sleep 3
adb shell dumpsys media_session | grep -E "state=|description=" | head -5 > shots/session.txt

adb logcat -d -b crash > shots/crash.txt
adb logcat -d | grep -E "AndroidRuntime|FATAL|Aura|$PKG" | tail -200 > shots/log.txt
adb shell pidof $PKG > shots/pid.txt
echo done
