#!/bin/bash
# Proba pachetului micșorat (R8) pe un emulator Android 15: pornește, rămâne deschis, fără clase lipsă, cu captură de ecran.
set -u
APK=$(ls app/build/outputs/apk/release/*.apk | head -1)
adb install -r "$APK" || exit 1
adb logcat -c
adb shell am start -W -n ro.latimp.app/.MainActivity
sleep 30
adb exec-out screencap -p > ../smoke.png
adb logcat -d > ../smoke-log.txt
if ! adb shell pidof ro.latimp.app >/dev/null; then echo "::error::Aplicația s-a oprit pe emulator"; tail -150 ../smoke-log.txt; exit 1; fi
if grep -E "FATAL EXCEPTION|ClassNotFoundException|NoSuchMethodException|NoClassDefFoundError|Unable to find plugin" ../smoke-log.txt; then echo "::error::Lipsesc clase sau metode după R8"; exit 1; fi
echo "Proba pe emulator: aplicația rulează"
