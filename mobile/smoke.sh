#!/bin/bash
# Proba pachetului micșorat (R8) pe un emulator Android 15: pornește, rămâne deschis, fără clase lipsă, cu captură de ecran.
set -u
APK=$(ls app/build/outputs/apk/release/*.apk | head -1)
adb install -r "$APK" || exit 1
adb logcat -c
adb shell am start -W -n ro.latimp.app/.MainActivity
sleep 30
adb exec-out screencap -p > ../smoke.png
PID=$(adb shell pidof ro.latimp.app | tr -d '\r')
# doar jurnalul aplicației LaTimp (restul emulatorului are erorile lui) și jurnalul de blocări
adb logcat -d -b crash > ../smoke-crash.txt
if [ -z "$PID" ]; then echo "::error::Aplicația s-a oprit pe emulator"; cat ../smoke-crash.txt | tail -80; exit 1; fi
adb logcat -d --pid="$PID" > ../smoke-log.txt
if grep -E "ro\.latimp\.app" ../smoke-crash.txt; then echo "::error::Aplicația a avut o blocare"; exit 1; fi
if grep -E "ClassNotFoundException|NoSuchMethodException|NoClassDefFoundError|Unable to find plugin|PluginLoadException" ../smoke-log.txt; then echo "::error::Lipsesc clase sau metode după R8"; exit 1; fi
echo "Jurnalul aplicației: $(wc -l < ../smoke-log.txt) rânduri"; grep -iE "Capacitor|LtNative|Console" ../smoke-log.txt | tail -20
echo "Proba pe emulator: aplicația rulează"
