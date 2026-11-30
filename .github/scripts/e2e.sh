#!/usr/bin/env bash
# Vérifie le voile sur un émulateur, avec l'appli factice.
set -euo pipefail
APP=app.noscroll.android
out=screenshots; mkdir -p "$out"
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb install -r android/fixture/build/outputs/apk/debug/fixture-debug.apk
printf '<?xml version="1.0" encoding="utf-8"?><map><boolean name="consent" value="true" /><boolean name="block_INSTAGRAM" value="true" /></map>' > settings.xml
adb push settings.xml /data/local/tmp/settings.xml
adb shell chmod 644 /data/local/tmp/settings.xml
adb shell "run-as $APP mkdir -p shared_prefs"
adb shell "run-as $APP cp /data/local/tmp/settings.xml shared_prefs/settings.xml"
adb shell settings put secure enabled_accessibility_services $APP/app.noscroll.service.BlockerService
adb shell settings put secure accessibility_enabled 1
sleep 5

open_screen() { adb shell am start -W -n com.instagram.android/app.noscroll.fixture.FixtureActivity --es screen "$1" >/dev/null; sleep 3; }
expect() { # expect <oui|non> <nom>
  local seen=non
  for _ in 1 2 3 4 5; do
    if adb shell dumpsys window windows | grep -q NoScrollVeil; then seen=oui; else seen=non; fi
    [ "$seen" = "$1" ] && break
    sleep 1
  done
  adb exec-out screencap -p > "$out/$2.png" || true
  echo "$2 : voile attendu=$1 obtenu=$seen"
  [ "$seen" = "$1" ]
}

adb shell input keyevent HOME; sleep 2
adb exec-out screencap -p > "$out/0-accueil.png"
adb shell am start -W -n $APP/app.noscroll.MainActivity >/dev/null; sleep 2
adb exec-out screencap -p > "$out/1-noscroll.png"
open_screen home;   expect non 2-home
open_screen reels;  expect oui 3-reels-bloques
sleep 3;            expect oui 4-voile-stable
adb shell input keyevent HOME; sleep 2; expect non 5-voile-retire
open_screen thread; expect non 6-conversation
open_screen reels;  expect non 7-video-recue
size=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); w=${size%x*}; h=${size#*x}
adb shell input swipe $((w/2)) $((h*7/10)) $((w/2)) $((h*2/10)) 300
expect oui 8-suivante-bloquee
