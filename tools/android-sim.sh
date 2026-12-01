#!/usr/bin/env bash
# Téléphone Android simulé avec NoScroll installé. Tout est rangé dans un seul dossier, sans sudo.
#   tools/android-sim.sh             installe si besoin, compile, lance
#   tools/android-sim.sh arreter     éteint le téléphone
#   tools/android-sim.sh supprimer   efface tout
#   NOSCROLL_GPU=swangle tools/android-sim.sh   si l'affichage est noir ou plante
set -euo pipefail
repo=$(cd "$(dirname "$0")/.." && pwd)
base="${NOSCROLL_SIM:-$HOME/.local/share/noscroll-sim}"
export JAVA_HOME="$base/jdk" ANDROID_HOME="$base/sdk" ANDROID_USER_HOME="$base/android" ANDROID_AVD_HOME="$base/avd"
export GRADLE_USER_HOME="$base/gradle"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
version="${NOSCROLL_ANDROID:-36}" # 34 = ancien téléphone
image="system-images;android-$version;google_apis_playstore;x86_64"
avd=noscroll
[ "$version" = 34 ] || avd="noscroll$version"
serial=emulator-5580
app=app.noscroll.android
say() { printf '\n\033[1m%s\033[0m\n' "$*"; }
die() { printf '\n%s\n' "$*" >&2; exit 1; }

if [ "${1:-}" = arreter ]; then
  adb -s $serial emu kill
  exit
fi

if [ "${1:-}" = supprimer ]; then
  [ -f "$base/.noscroll-sim" ] || die "Rien à supprimer dans $base"
  adb -s $serial emu kill 2>/dev/null || true
  sleep 3
  rm -rf -- "$base"
  say "Simulateur supprimé."
  exit
fi

[ -r /dev/kvm ] && [ -w /dev/kvm ] || die "L'accélération matérielle n'est pas accessible. Lance :
  sudo usermod -aG kvm $USER
puis redémarre le PC et relance ce script."

mkdir -p "$base" "$ANDROID_USER_HOME" "$ANDROID_AVD_HOME"
touch "$base/.noscroll-sim"

if [ ! -x "$JAVA_HOME/bin/javac" ]; then
  say "1/5 Java"
  mkdir -p "$base/jdk.tmp"
  curl -fL# 'https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse' | tar xz -C "$base/jdk.tmp" --strip-components=1
  mv "$base/jdk.tmp" "$JAVA_HOME"
fi

if [ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]; then
  say "2/5 Outils Android de Google"
  tmp=$(mktemp -d)
  curl -fL# https://dl.google.com/android/repository/commandlinetools-linux-12266719_latest.zip -o "$tmp/tools.zip"
  echo "47e61d3bb57b5e907a74f225a767a767a8b4d7a5  $tmp/tools.zip" | sha1sum -c --quiet
  unzip -q "$tmp/tools.zip" -d "$tmp"
  mkdir -p "$ANDROID_HOME/cmdline-tools"
  mv "$tmp/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
  rm -rf -- "$tmp"
fi

if [ ! -x "$ANDROID_HOME/emulator/emulator" ] || [ ! -d "$ANDROID_HOME/system-images/android-$version/google_apis_playstore/x86_64" ]; then
  [ -f "$ANDROID_HOME/licenses/android-sdk-license" ] || { say "3/5 Licences Google : lis-les et réponds y pour accepter"; sdkmanager --licenses; }
  say "Téléchargement du téléphone Android (plusieurs Go, une seule fois)"
  sdkmanager --install platform-tools emulator "platforms;android-36" "$image"
fi

if [ ! -f "$ANDROID_AVD_HOME/$avd.ini" ]; then
  echo no | avdmanager create avd -n "$avd" -k "$image" -d pixel_6
fi
# Écran allégé et mémoire limitée pour rester fluide. Remplace les valeurs au lieu de les répéter.
set_avd() { sed -i "/^$1=/d" "$config"; echo "$1=$2" >> "$config"; }
config="$ANDROID_AVD_HOME/$avd.avd/config.ini"
set_avd hw.keyboard yes
set_avd hw.ramSize 3072M
set_avd hw.gpu.enabled yes
set_avd hw.gpu.mode "${NOSCROLL_GPU:-host}"
set_avd hw.lcd.width 720
set_avd hw.lcd.height 1600
set_avd hw.lcd.density 280
set_avd showDeviceFrame no
set_avd disk.dataPartition.size 8G
sed -i '/^skin\./d' "$config"
set_avd skin.name 720x1600
set_avd skin.path 720x1600

say "4/5 Compilation de NoScroll"
(cd "$repo/android" && ./gradlew -q --no-daemon -Pkotlin.compiler.execution.strategy=in-process :app:assembleDebug)

say "5/5 Démarrage du téléphone"
if ! adb devices | grep -q "^$serial"; then
  nohup emulator -avd "$avd" -port 5580 -gpu "${NOSCROLL_GPU:-host}" -no-snapshot-load -no-boot-anim > "$base/emulator.log" 2>&1 &
fi
adb -s $serial wait-for-device
for _ in $(seq 1 120); do
  [ "$(adb -s $serial shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break
  sleep 2
done
[ "$(adb -s $serial shell getprop sys.boot_completed | tr -d '\r')" = 1 ] || die "Le téléphone n'a pas démarré. Journal : $base/emulator.log"
adb -s $serial install -r "$repo/android/app/build/outputs/apk/debug/app-debug.apk"
adb -s $serial shell am start -n $app/app.noscroll.MainActivity > /dev/null
adb -s $serial shell settings put global window_animation_scale 0.5
adb -s $serial shell settings put global transition_animation_scale 0.5
say "Prêt : NoScroll est ouvert dans le téléphone."
