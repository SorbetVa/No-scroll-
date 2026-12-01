#!/usr/bin/env bash
# Vérifie le voile sur un émulateur, avec l'appli factice.
set -Eeuo pipefail
APP=app.noscroll.android
out=screenshots; mkdir -p "$out"
fail() {
  local line=$1
  local svc win focus crash
  svc=$(adb shell dumpsys accessibility | grep -iE 'Bound services|Enabled services|Crashed services' | tr '\n' ' ' || true)
  win=$(adb shell dumpsys window windows | grep -E 'Window #' | head -12 | tr '\n' ' ' || true)
  focus=$(adb shell dumpsys window | grep -E 'mCurrentFocus' | head -1 || true)
  crash=$(adb logcat -d -b crash | tail -25 | tr '\n' '~' || true)
  echo "::error title=e2e ligne $line::$(tail -1 "$out/resultats.txt" 2>/dev/null || true)"
  echo "::error title=ecran::$(adb shell wm size | tr "\n" " ") $(adb shell wm density | tr "\n" " ") prefs=$(adb shell "run-as $APP cat shared_prefs/settings.xml" | tr "\n" " ")"
  echo "::error title=trace::$(adb logcat -d -s NoScroll:D | tail -40 | cut -c34- | tr "\n" "~")"
  echo "::error title=service::$svc"
  echo "::error title=fenetres::$focus $win"
  echo "::error title=crash::${crash:-aucun}"
}
trap 'fail $LINENO' ERR
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb install -r android/fixture/build/outputs/apk/debug/fixture-debug.apk
# La première minute, l'émulateur est parfois saturé.
sleep 20
adb shell settings put global hide_error_dialogs 1
configure() { # configure <réglages en plus>
  echo '<?xml version="1.0" encoding="utf-8"?><map><boolean name="consent_2" value="true" /><boolean name="block_INSTAGRAM" value="true" />EXTRA</map>' | sed "s#EXTRA#$1#" > settings.xml
  adb push settings.xml /data/local/tmp/settings.xml
  adb shell chmod 644 /data/local/tmp/settings.xml
  adb shell "run-as $APP mkdir -p shared_prefs"
  adb shell "run-as $APP cp /data/local/tmp/settings.xml shared_prefs/settings.xml"
  # Réinstaller relance le processus, qui relit ses réglages, sans désactiver le service.
  adb install -r android/app/build/outputs/apk/debug/app-debug.apk
  sleep 2
  adb shell settings put secure enabled_accessibility_services $APP/app.noscroll.service.BlockerService
  adb shell settings put secure accessibility_enabled 1
  sleep 5
  local n
  for n in 1 2 3 4 5 6 7 8 9 10; do
    adb shell dumpsys accessibility > dump.txt
    if grep -q 'Bound services:{Service' dump.txt; then return 0; fi
    sleep 3
  done
  return 1
}

open_screen() { adb shell am start -W -n com.instagram.android/app.noscroll.fixture.FixtureActivity --es screen "$1" >/dev/null; sleep 3; }
expect() { # expect <oui|non> <nom>
  local seen=non
  for _ in 1 2 3 4 5; do
    if adb shell dumpsys window windows | grep -q NoScrollVeil; then seen=oui; else seen=non; fi
    [ "$seen" = "$1" ] && break
    sleep 1
  done
  adb exec-out screencap -p > "$out/$2.png" || true
  echo "$2 : voile attendu=$1 obtenu=$seen" | tee -a "$out/resultats.txt"
  [ "$seen" = "$1" ]
}

configure ''
adb shell input keyevent HOME; sleep 2
adb exec-out screencap -p > "$out/0-accueil.png"
adb shell am start -W -n $APP/app.noscroll.MainActivity >/dev/null; sleep 2
adb exec-out screencap -p > "$out/1-noscroll.png"
open_screen home;   expect non 2-home
open_screen reels;  expect oui 3-reels-bloques
sleep 3;            expect oui 4-voile-stable
adb shell input keyevent HOME; sleep 2; expect non 5-voile-retire
# Par défaut, une vidéo reçue en message est bloquée aussi.
open_screen thread; expect non 6-conversation
open_screen reels;  expect oui 7-video-recue-bloquee
adb shell input keyevent HOME; sleep 2; expect non 8-voile-retire
# Option : première vidéo seulement, sans seconde chance en rouvrant.
configure '<boolean name="first_INSTAGRAM" value="true" />'
size=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); w=${size%x*}; h=${size#*x}
open_screen home;  expect non 9-home
open_screen reels; expect non 10-premiere-visible
adb shell input swipe $((w/2)) $((h*7/10)) $((w/2)) $((h*2/10)) 300
expect oui 11-suivante-bloquee
open_screen home; expect non 12-sortie
open_screen reels; expect oui 13-rouvrir-bloque
adb shell input keyevent HOME; sleep 2
# Option : vidéos reçues autorisées.
configure '<boolean name="messages_INSTAGRAM" value="false" />'
size=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); w=${size%x*}; h=${size#*x}
bad=0
for n in 1 2 3 4 5 6; do
  adb logcat -c || true
  open_screen thread; expect non "6-conversation-$n" || bad=1
  open_screen reels;  expect non "7-video-recue-$n" || bad=1
  adb shell input swipe $((w/2)) $((h*7/10)) $((w/2)) $((h*2/10)) 300
  expect oui "8-suivante-bloquee-$n" || bad=1
  echo "::notice title=essai $n $(tail -1 "$out/resultats.txt")::$(adb logcat -d -s NoScroll:D | grep -v beginning | cut -c34- | tail -30 | tr '\n' '~')"
  adb shell input keyevent HOME; sleep 2
done
[ "$bad" = 0 ]
