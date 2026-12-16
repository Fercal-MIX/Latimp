#!/bin/bash
# Rulează în emulator: proba de preluare peste aplicația Capacitor reală (import.json, import.png), apoi zi.png și noapte.png.
set -e
kotlin_apk=$(ls "$PWD"/app-debug.apk 2>/dev/null || ls "$PWD"/*.apk | grep -v latimp.apk | head -1)

# 1. Aplicația Capacitor de test (debuggable, aceeași cheie), cu date semănate în localStorage
gh release download ota-latest -p latimp.apk -R "$GITHUB_REPOSITORY" --clobber
# Amprenta cheii de semnare a ambelor APK-uri (diagnostic: actualizarea cere aceeași cheie)
for a in latimp.apk "$kotlin_apk"; do [ -f "$a" ] && "$(ls -d "$ANDROID_HOME"/build-tools/*/ | tail -1)apksigner" verify --print-certs "$a" | grep 'SHA-256'; done || true
adb install latimp.apk
adb shell am start -n ro.latimp.app/.MainActivity
for i in $(seq 60); do pid=$(adb shell pidof ro.latimp.app | tr -d '\r') && [ -n "$pid" ] && break; sleep 1; done
adb forward tcp:9222 localabstract:webview_devtools_remote_$pid
node android/tools/seed-webview.mjs 9222
sleep 3 # lasă WebView-ul să scrie pe disc înainte de oprire
adb shell am force-stop ro.latimp.app
adb forward --remove tcp:9222

# 2. Aplicația Kotlin peste ea (actualizare), preia datele la prima pornire
adb install -r "$kotlin_apk"
adb shell cmd locale set-app-locales ro.latimp.app --locales ro-RO # Agenda în română, ca referința
adb shell am start -n ro.latimp.app/.MainActivity
sleep 8
adb shell run-as ro.latimp.app cat files/buzunar.v2.json > import.json
adb exec-out screencap -p > import.png
cat import.json
grep -q Netflix import.json
# cheile care nu țin de agendă ajung și ele în copia de siguranță
adb shell run-as ro.latimp.app cat files/legacy-localstorage.json | grep -q latimp.proba

# 3. Capturile de zi și noapte
adb shell cmd uimode night no
adb shell am start -n ro.latimp.app/.MainActivity
sleep 8
adb exec-out screencap -p > zi.png
adb shell cmd uimode night yes
sleep 5
adb exec-out screencap -p > noapte.png

# 4. Agenda derulată (zi): agenda-1 sus, apoi câte un ecran în jos
adb shell cmd uimode night no
adb shell am force-stop ro.latimp.app
adb shell am start -n ro.latimp.app/.MainActivity
sleep 8
for i in 1 2 3 4; do
  adb exec-out screencap -p > agenda-$i.png
  adb shell input swipe 540 1900 540 700 400
  sleep 2
done
