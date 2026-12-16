#!/bin/bash
# Rulează în emulator: instalează APK-ul și face capturile zi.png și noapte.png.
set -e
adb install -r *.apk
adb shell cmd uimode night no
adb shell am start -n ro.latimp.app/.MainActivity
sleep 8
adb exec-out screencap -p > zi.png
adb shell cmd uimode night yes
sleep 5
adb exec-out screencap -p > noapte.png
