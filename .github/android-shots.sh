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
# DevTools a expirat o dată: până la 3 încercări
for t in 1 2 3; do node android/tools/seed-webview.mjs 9222 && break; [ $t = 3 ] && exit 1; sleep 5; done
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

# 5. Proba de adăugare/editare/ștergere (după preluare, deci scrierile sunt permise); fără animații, ca să nu prindem cadre la mijloc
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
trap 'adb exec-out screencap -p > fail.png; adb logcat -d -t 80 | tail -80' ERR # diagnostic la eșec
ui() { node android/tools/ui.mjs "$@"; }
# exact un abonament „Proba” de 9 lei în fișierul de pe disc
has_proba() { adb shell run-as ro.latimp.app cat files/buzunar.v2.json | node -e 'const i=JSON.parse(require("fs").readFileSync(0,"utf8")).items.filter(x=>x.n==="Proba");process.exit(i.length===1&&i[0].g==="sub"&&i[0].p===9?0:1)'; }
adb shell cmd uimode night no
adb shell am force-stop ro.latimp.app
adb shell am start -n ro.latimp.app/.MainActivity
ui tap "Adaugă un termen"
ui find "Abonament" >/dev/null; sleep 1
adb exec-out screencap -p > add-menu.png
ui tap "Abonament"
ui find "Salvează" >/dev/null; sleep 1
adb exec-out screencap -p > add-sheet.png
ui edit 1; adb shell input text Proba
ui edit 2; adb shell input text 9
# tastatura moale (dacă apare) acoperă „Salvează”
adb shell dumpsys input_method | grep -q 'mInputShown=true' && adb shell input keyevent 4
ui tap "Salvează"
for i in $(seq 10); do has_proba && break; sleep 1; done; has_proba # scris pe disc imediat
ui find "Proba" --has --scroll >/dev/null; sleep 1
adb exec-out screencap -p > after-save.png
adb shell am force-stop ro.latimp.app
adb shell am start -n ro.latimp.app/.MainActivity
ui find "Proba" --has --scroll >/dev/null # cardul vine de pe disc, după repornire
has_proba
# Editează din „⋯” de pe card
ui more "Proba"
ui tap "Editează"
ui find "Salvează" >/dev/null; sleep 1
adb exec-out screencap -p > edit-sheet.png
# Șterge de două ori, apoi „Anulează” în cele 5 s
ui tap "Șterge" --scroll; sleep 1
ui tap "Apasă din nou ca să ștergi" --scroll
(sleep 0.7; adb exec-out screencap -p > undo.png) & # în paralel cu căutarea lui „Anulează”, ca să nu întârzie atingerea
ui tap "Anulează"
wait
ui find "Proba" --has --scroll >/dev/null
sleep 7 # după fereastra de 5 s: o ștergere rămasă în urmă ar fi pe disc până acum
has_proba
