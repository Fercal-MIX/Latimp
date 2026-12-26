#!/bin/bash
# Proba 3c pe emulator, peste aplicația veche adevărată: PIN-ul vechi, widgetul pus dinainte, textul partajat, notificarea și formularul sub ecranul blocat, Recentele, resetarea prin cod, ștergerea datelor, amprenta. La sfârșit, Familia (android-family.sh).
# Pașii sunt independenți: unul picat își lasă diagnosticul (fail-<pas>*), proba merge mai departe și iese cu eroare la sfârșit.
# PIN-ul probei e 1234, iar 0000 e cel greșit. Verificările de ecran folosesc capturi (px.mjs) și textele tuturor ferestrelor (ui.mjs --all).
set -eE
. .github/android-common.sh
stop_app() { closed; } # aici nimic nu oprește aplicația cu forța: ar opri și alarmele, și widgetul
failed=() ran=0
# try <funcție> <ce dovedește>: `set -e` rămâne pornit înăuntru, deci nu merge în `if` sau `||`
try() {
  if [[ ! $1 =~ ${PASI:-.} ]]; then return 0; fi # rulare parțială, cerută din „pasi”
  ran=$((ran + 1)); FAIL=fail-$1; step "$1: $2"; set +e; trap - ERR
  (set -eE; trap 'diag >&2' ERR; "$1"); local rc=$?
  set -e; trap 'diag >&2' ERR; FAIL=fail
  if [ $rc = 0 ]; then echo "=== BUN: $1"; else failed+=("$1"); echo "=== PICAT: $1"; fi
}

SECRET='Dentist|Netflix|Spotify|Dacia|Enel|TextulMeu|Trimite către LaTimp|^Agend'
W=ro.latimp.app
home() { adb shell input keyevent 3; sleep 1; }
back() { adb shell input keyevent 4; sleep 1; }
start() { adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $W/.MainActivity >/dev/null; } # ca din lansator
share() { adb shell "am start -a android.intent.action.SEND -t text/plain -p $W --es android.intent.extra.TEXT '$1'" | tee >(cat >&2) | grep -q "Starting: Intent"; } # după filtrul din manifest, nu după numele ecranului
front() { adb shell dumpsys activity activities | grep -m1 -oE '(top)?ResumedActivity.*' ; }
background() { for i in 1 2 3 4 5; do if ! front | grep -q $W; then return 0; fi; sleep 1; done; echo "aplicația e tot în față: $(front)"; return 1; }
gone() { for i in $(seq 10); do if ui absent "$@" 2>/dev/null; then return 0; fi; sleep 1; done; ui absent "$@"; }
pin() { ui taps ${1:0:1} ${1:1:1} ${1:2:1} ${1:3:1}; } # pe tastele de pe ecran
pad() { ui find "Introdu PIN-ul" >/dev/null; }
covered() { ui absent "$SECRET" --re --all; } # nimic din agendă, în nicio fereastră
unlock() { pad; covered; pin 1234; gone "Introdu PIN-ul"; }
says() { ui find "$1" --re >/dev/null; }
px() { node android/tools/px.mjs "$@"; }
# film <nume> <comandă…>: tot ce apare pe ecran în 10 s în jurul comenzii, cadru cu cadru. Comanda e scurtă (fără `ui`, care caută secunde întregi), ca filmul să prindă deschiderea
film() {
  local n=$1 p; shift; adb shell rm -f /data/local/tmp/film.mp4
  adb shell screenrecord --time-limit 10 /data/local/tmp/film.mp4 & p=$!
  sleep 2; "$@"; wait $p; adb pull /data/local/tmp/film.mp4 $n.mp4 >/dev/null
  ffmpeg -v error -y -i $n.mp4 -vf "mpdecimate,scale=216:-1,tile=8x2" -frames:v 1 film-$n.png
}
kb_shown() { adb shell dumpsys input_method | grep -q 'mInputShown=true'; }
kb() { for i in $(seq 10); do if kb_shown; then return 0; fi; sleep 1; done; echo "tastatura nu a apărut"; return 1; }
# write <n> <text>: în al n-lea câmp; tastatura emulatorului mai pierde câte o literă
write() {
  local i got; for i in 1 2 3; do
    ui edit $1 >/dev/null; adb shell input keyevent 123 $(printf '67 %.0s' {1..20}); adb shell input text "$2"; sleep 1
    got=$(ui edit $1 --text); if [ "$got" = "$2" ]; then return 0; fi; echo "scris „$2”, citit „$got”"
  done; return 1
}
# widget: „id componentă gazdă” pentru fiecare widget LaTimp de pe ecranul principal, după sistem
widget() { adb shell dumpsys appwidget | tr -d '\r' | node -e '
const x=require("fs").readFileSync(0,"utf8").split(/^Widgets:.*$/m)[1]?.split(/^\S/m)[0]??"";
for(const w of x.split(/\n(?=\s*\[\d+\] )/)){const c=w.match(/ro\.latimp\.app\/[\w.]+/);if(c)console.log(w.match(/id=(\d+)/)?.[1],c[0],w.match(/com\.\w+\.launcher3|nexuslauncher/)?.[0])}'; }
widget_data() { adb shell run-as $W cat shared_prefs/latimp_widget.xml; }
# on_home <expresie>: textul se vede pe ecranul principal, deci în widgetul desenat de lansator
on_home() { home; ui find "$1" --re >/dev/null; }
not_home() { home; gone "$1" --re; }
# files: fișierele aplicației; pică dacă nu are cum să le vadă, ca o listă goală să însemne într-adevăr „nimic” (se cere cu left=$(files), nu cu `if files | …`)
files() { adb shell run-as $W pwd | grep -q $W || return 1; adb shell "run-as $W find . -type f" | tr -d '\r'; }
pkg_alarms() { adb shell dumpsys alarm | tr -d '\r' | grep -E 'Alarm\{[0-9a-f]+ type [0-9]+ .*ro\.latimp\.app' | sed 's/^ *//' | sort -u || true; }
log_size() { curl -s $FAKE/_log | node -e 'console.log(JSON.parse(require("fs").readFileSync(0,"utf8")).length)'; }
more() { ui tap "Mai mult" --last >/dev/null; sleep 1; for i in 1 2 3; do adb shell input swipe 540 1700 540 600 300; done; sleep 1; }
new_pin() { ui tap "Blocare cu PIN"; ui find "Alege un PIN de 4 cifre" >/dev/null; pin 1234; ui find "Scrie din nou PIN-ul" >/dev/null; pin 1234; gone "Scrie din nou PIN-ul"; }
# kb_top: unde începe tastatura
kb_top() {
  local top; adb shell dumpsys window | tr -d '\r' > window.tmp
  top=$(grep -E 'ime' window.tmp | grep -oE 'rame=\[0,[0-9]+\]\[1080,[0-9]+\],? m?[vV]isible=true' | grep -oE '^rame=\[0,[0-9]+' | grep -oE '[0-9]+$' | sort -rn | head -1); [ -n "$top" ] || { grep -iE 'ime|InputMethod' window.tmp | head -40 >&2; return 1; }
  echo "$top"
}
snap() { # ultima imagine a ecranului păstrată de sistem pentru Recente
  local id; sleep 3; id=$(adb shell dumpsys activity recents | grep -oE 'Task\{[^}]*#[0-9]+[^}]*ro\.latimp\.app' | head -1 | grep -oE '#[0-9]+' | tr -d '#')
  adb exec-out su 0 cat /data/system_ce/0/snapshots/$id.jpg > snap.jpg; ffmpeg -v error -y -i snap.jpg $1.png; rm snap.jpg
}
months=(ian feb mar apr mai iun iul aug sept oct nov dec)
short() { echo "$((10#${1:8:2})) ${months[10#${1:5:2} - 1]}"; }

FAIL=fail-pregatire; step "Aplicația veche, cu date, cont, PIN și o încercare greșită"
adb logcat -G 16M
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 0; done
adb shell settings put global hide_error_dialogs 1
awake
old_app
for t in 1 2 3; do node android/tools/seed-webview.mjs 9222 $FAKE $(($(phone_now) + 259200)) 09:00 1234 >/dev/null && break; [ $t = 3 ] && exit 1; sleep 5; done
sleep 3
widget_data | grep -q Dentist # scris de aplicația veche, prin pluginul ei

# app_icon <nume>: pictograma și numele aplicației, din ecranul ei din setările telefonului
app_icon() {
  local x y x2 y2; adb shell am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:$W >/dev/null; sleep 3
  read -r x y x2 y2 < <(ui find LaTimp --box); shot $1; ffmpeg -v error -y -i $1.png -vf "crop=1080:$((y2 - 150)):0:150" $1-crop.png; home
}
icon_old() { app_icon icon-old; }
try icon_old "pictograma aplicației vechi"

widget_placed() {
  home; shot widget-1-home
  adb shell input swipe 540 1100 540 1100 1500; sleep 1; shot widget-2-menu
  ui tap '^Widgets$' --re; sleep 3; shot widget-3-list
  ui tap LaTimp --scroll; sleep 2; shot widget-4-app; ui texts
  # la o atingere pe previzualizare lansatorul arată butonul „Add”, care pune widgetul pe ecran
  # derulat încet (fără avânt), ca butonul să nu ajungă sub bara de navigare: acolo atingerea lui ar fi „Acasă”
  ui find '4 × 2' --scroll >/dev/null; adb shell input swipe 540 1700 540 1200 1500; sleep 1; ui tap "LaTimp widget, 4 wide by 2 high" --has; ui tap '^(Add|ADD)$' --re; sleep 3; shot widget-5-added
  home; [ -n "$(widget)" ]; echo "Widget pus: $(widget)"
  ui find Dentist >/dev/null; ui find Netflix >/dev/null; shot widget-old-app
}
try widget_placed "widgetul aplicației vechi e pus din lansator și arată termenele"

FAIL=fail-actualizare; step "Actualizarea peste aplicația veche"
closed; adb forward --remove tcp:9222; old_firebase
is_offline || { echo "rețeaua a revenit cât rula aplicația veche"; false; }
widget > widget.before
adb install -r "$kotlin_apk"
online; adb logcat -c
adb shell cmd locale set-app-locales $W --locales ro-RO
sleep 5

widget_survives() {
  widget | tee >(cat >&2) | cmp - widget.before; [ -s widget.before ]
  left=$(files); if grep -E 'buzunar|legacy|lock\.json|lock-tries' <<<"$left"; then echo "ceva a fost preluat fără ecran"; false; fi
  adb logcat -d -b events | grep -E 'am_proc_start.*,ro\.latimp\.app,.*LtWidget|am_proc_start.*,ro\.latimp\.app,' | tail -3 || true
  on_home Dentist; ui find Netflix >/dev/null; shot widget-updated
}
try widget_survives "același widget, cu datele vechi, înainte de prima deschidere"

icon_same() { app_icon icon-new; px same icon-old-crop.png icon-new-crop.png; }
try icon_same "după actualizare, aceeași pictogramă"

first_open() {
  home
  if [ -s widget.before ]; then read -r x y < <(ui find Dentist); film first adb shell input tap $x $y; else film first start; fi # atingerea widgetului deschide aplicația
  pad; covered; front | grep -q $W; shot pad
  adb shell run-as $W cat files/lock-tries.json | tee >(cat >&2) | grep -q '"n":1' # greșeala din aplicația veche
  if adb shell run-as $W cat files/legacy-localstorage.json | grep -q 'latimp.lock\|latimp.lkf'; then echo "PIN-ul vechi a rămas în copie"; false; fi
  ui taps 1 2; sleep 1; adb exec-out screencap -p > pad-two.png; ui taps 0 0; says '^PIN greșit\.$'; shot pad-wrong; covered
  for i in 1 2; do pin 0000; sleep 2; says '^PIN greșit\.$'; done
  pin 0000; says '^Prea multe încercări\. Mai așteaptă' # a cincea cu cea din aplicația veche
  shot pad-wait; covered
  pin 1234; sleep 2; pad; covered # nici PIN-ul bun nu trece cât ține pauza
  sleep 30; pin 1234; gone "Introdu PIN-ul"
  ui find "$SECRET" --re --all >/dev/null # aceeași privire care mai sus nu găsea nimic
  ui find "Adaugă un termen" >/dev/null; sleep 6; shot agenda
  px hidden agenda.png first.mp4 10 pad.png; px hidden agenda.png pad.png
  chk 'f("Netflix") && f("Buletin nou") && s.acct.e==="ana@test.ro"'
}
try first_open "PIN-ul vechi blochează de la primul cadru, cu tot cu greșeala veche, apoi deblochează"

widget_new() {
  home; widget_data; for i in $(seq 10); do if ! widget_data | grep -q Dentist; then break; fi; sleep 1; done
  if widget_data | grep -E 'Dentist|Netflix'; then echo "titluri cu PIN pornit"; false; fi
  widget_data | grep -q Termen; on_home '^Termen$'; not_home 'Dentist|Netflix'; shot widget-pin
}
try widget_new "cu PIN, widgetul arată „Termen”"

return_film() {
  closed; start; unlock; ui find "Adaugă un termen" >/dev/null; sleep 6; shot agenda
  home; film return start; pad; covered; shot pad-return
  px same pad.png pad-return.png; px hidden agenda.png return.mp4 10 pad.png
  pin 1234; gone "Introdu PIN-ul"
}
try return_film "la întoarcere, niciun cadru cu agenda înainte de PIN"

pad_over_form() {
  closed; start; unlock
  ui tap "Adaugă un termen"; ui tap "Abonament"; ui find "Nume" >/dev/null; sleep 1
  write 1 TextulMeu; kb; shot form-typed
  home; film form start; pad; covered; shot pad-over-form
  if kb_shown; then echo "tastatura formularului e peste ecranul blocat"; false; fi
  px same pad.png pad-over-form.png; px hidden form-typed.png form.mp4 10 pad.png
  back; background; [ -n "$(app_pid)" ]; shot back-home
  start; unlock; [ "$(ui edit 1 --text)" = TextulMeu ]; shot form-back
  # un text partajat cât formularul e deschis și aplicația blocată
  home; share "$BILL"; pad; covered
  pin 1234; gone "Introdu PIN-ul"; [ "$(ui edit 1 --text)" = TextulMeu ]; hidekb; sleep 1; shot form-share-waits
  back; ui find "Trimite către LaTimp" >/dev/null; ui find "214 lei" >/dev/null; ui find "^$(short $due)" --re >/dev/null; sleep 1; shot share-bill
  night share-bill-night "Trimite către LaTimp"
  ui tap "Salvează" --scroll
  chk "f('Enel') && f('Enel').p===214.37 && f('Enel').d==='$due' && f('Enel').g==='fac'"
  ui card "Curent · Enel" '214 lei' --scroll >/dev/null; shot share-saved
  if widget_data | grep Enel; then false; fi; on_home '^în 2 zile$'
}
due=$(date -d '+2 days' +%F); BILL="Factura Enel, total de plată 214,37 lei, scadentă $(date -d "$due" +%d.%m.%Y)"
try pad_over_form "ecranul blocat peste formular; Înapoi; textul partajat așteaptă; Salvează; widgetul"

share_locked() {
  closed; film share share "Programare la dentist, cabinetul din centru"; pad; covered; shot pad-share
  px same pad.png pad-share.png; px hidden agenda.png share.mp4 10 pad.png
  pin 1234; gone "Introdu PIN-ul"; ui find "Trimite către LaTimp" >/dev/null; ui find "nu am găsit-o" >/dev/null; sleep 1; shot share-no-date
  back; ui tap "Adaugă un termen"; ui find "Din mesaj sau e-mail" >/dev/null; sleep 1; shot add-menu
  ui tap "Din mesaj sau e-mail"; ui find "Trimite către LaTimp" >/dev/null; sleep 1; hidekb; shot share-empty
}
try share_locked "text partajat cu aplicația închisă și blocată"

notif_locked() {
  local t h title body; t=$((($(phone_now) + 160) / 60 * 60)); h=$(adb shell date -d @$t +%H:%M | tr -d '\r')
  put "s.nt.h='$h'"; start; pad; alarm_at $t
  IFS='|' read -r title body < <(adb shell run-as $W cat files/remind.json | node -e 'const p=JSON.parse(require("fs").readFileSync(0,"utf8")).plan[0];console.log(p.title+"|"+p.body)')
  closed; rings_at $t "$title" "$body"; closed
  adb shell cmd statusbar expand-notifications; ui find "$title" >/dev/null; shot notif-shade
  read -r x y < <(ui find "$title"); film notif adb shell input tap $x $y; pad; covered; shot pad-notif; px same pad.png pad-notif.png; px hidden agenda.png notif.mp4 12 pad.png
  pin 1234; gone "Introdu PIN-ul"; ui find "Nume sau titlu" >/dev/null; [ "$(ui edit 1 --text)" = "$title" ]; hidekb; shot notif-form
  back
}
try notif_locked "atingerea unei notificări: întâi PIN-ul, apoi termenul"

recents_pin() {
  closed; start; unlock; ui find "Adaugă un termen" >/dev/null; sleep 5
  home; snap recents-snap-pin; adb shell input keyevent 187; sleep 3; shot recents-pin; home
  px blank recents-snap-pin.png
}
try recents_pin "Recentele nu arată nimic cu PIN"

looks() {
  closed; start; pad; ui taps 1 2; adb shell cmd uimode night yes; sleep 4; shot pad-night; adb shell cmd uimode night no; sleep 3
  adb shell wm user-rotation lock 1; sleep 4; shot pad-landscape; pad; covered; adb shell wm user-rotation lock 0; sleep 3; pad; covered
  adb shell settings put system font_scale 1.3; sleep 4; pad; covered; pin 0000; says '^PIN greșit\.$'; shot pad-large
  pin 1234; gone "Introdu PIN-ul"; share "$BILL"; ui find "Trimite către LaTimp" >/dev/null; sleep 1; shot share-large
  adb shell settings put system font_scale 1.0; sleep 4
  adb shell cmd locale set-app-locales $W --locales en-US; sleep 4; ui find "Send to LaTimp" >/dev/null; shot share-en
  back; home; start; ui find "Enter your PIN" >/dev/null; pin 0000; says '^Wrong PIN\.$'; shot pad-en
  ui tap "I forgot my PIN"; ui find "Forgot your PIN?" >/dev/null; shot forgot-en
  back; pin 1234; gone "Enter your PIN"
}
looks_end() { adb shell settings put system font_scale 1.0; adb shell cmd uimode night no; adb shell wm user-rotation lock 0; adb shell cmd locale set-app-locales $W --locales ro-RO; sleep 3; }
try looks "noapte, culcat, text mare, engleză"
looks_end

reset_code() {
  local mark top f b; mark=$(log_size)
  closed; start; pad; ui tap "Am uitat PIN-ul"; ui find "Ai uitat PIN-ul?" >/dev/null; covered; ui find 'an•••@test\.ro' --re >/dev/null; shot forgot
  ui tap "Trimite codul"; ui find "Codul din e-mail" >/dev/null; if ! kb; then ui edit 1; kb; fi; sleep 1; shot code-keyboard; covered
  # câmpul și butonul lui stau deasupra tastaturii
  top=$(kb_top)
  f=$(ui find "Codul din e-mail" --box); b=$(ui find "Șterge PIN-ul" --box); echo "tastatura începe la $top; câmpul $f; butonul $b"
  [ "${f##* }" -le "$top" ]; [ "${b##* }" -le "$top" ]
  hidekb; ui tap "Trimite alt cod" --scroll; says '^Poți cere alt cod peste'; shot code-cooldown
  # Android oprește aplicația cât se citește e-mailul
  closed; start; pad; ui tap "Am uitat PIN-ul"; ui find "Codul din e-mail" >/dev/null; write 1 00000000; ui tap "Șterge PIN-ul"
  says '^Codul nu e bun sau a expirat'; hidekb; shot code-bad; covered; night code-night "Codul nu e bun"
  write 1 12345678; ui tap "Șterge PIN-ul"; for i in 1 2 3; do sleep 0.7; adb exec-out screencap -p > code-done-$i.png; done; gone "Ai uitat PIN-ul?" # mesajul din insulă ține puțin
  ui find "Adaugă un termen" >/dev/null; [ "$(adb shell run-as $W cat files/lock.json | tr -d '\r')" = "{}" ]
  lchk "(a=>{const o=a.filter(x=>x.p==='/auth/v1/otp'),v=a.filter(x=>x.p==='/auth/v1/verify');return o.length===1&&o[0].create===false&&v.map(x=>x.s).join()==='403,200'})(l.slice($mark))"
  chk 'f("Netflix") && s.acct.e==="ana@test.ro"'
  closed; start; ui find "Adaugă un termen" >/dev/null; ui absent "Introdu PIN-ul"
}
try reset_code "PIN uitat: codul prin e-mail, și după oprirea procesului"

no_pin() {
  closed; start; ui find "Adaugă un termen" >/dev/null; sleep 5; shot agenda-no-pin
  home; snap recents-snap-no-pin; adb shell input keyevent 187; sleep 3; shot recents-no-pin; home
  echo "Fără PIN, rândul următor trebuie să fie PICAT:"; if px blank recents-snap-no-pin.png; then echo "verificarea Recentelor nu ar prinde nimic"; false; fi
  on_home Dentist; ui find 'Curent · Enel' >/dev/null; shot widget-new
  film open start; px seen agenda-no-pin.png open.mp4 # fără PIN se vede: filmul de mai sus ar fi prins agenda
}
try no_pin "fără PIN: titlurile revin în widget; Recentele și filmul prind agenda"

set_pin() {
  closed; start; ui find "Adaugă un termen" >/dev/null; more; shot rows-off
  ui tap "Blocare cu PIN"; ui find "Alege un PIN de 4 cifre" >/dev/null; shot choose; pin 1234; ui find "Scrie din nou PIN-ul" >/dev/null; shot again
  pin 0000; says '^PIN-urile nu se potrivesc'; shot mismatch
  pin 1234; ui find "Scrie din nou PIN-ul" >/dev/null; pin 1234; gone "Scrie din nou PIN-ul"; adb exec-out screencap -p > pin-on.png
  ui find "Schimbă PIN-ul" >/dev/null; sleep 4; shot rows-on; night rows-night "Schimbă PIN-ul"
  ui tap "Blocare cu PIN"; ui find "Scrie PIN-ul ca să oprești blocarea" >/dev/null; shot turn-off; ui tap "Renunță"; ui find "Schimbă PIN-ul" >/dev/null
  not_home 'Dentist|Netflix'; on_home '^Termen$'; start; unlock
}
try set_pin "alegerea PIN-ului din Mai mult; widgetul ascunde titlurile imediat"

wipe() {
  local mark left; curl -sf -X POST $FAKE/_fcm -d '{"on":true}' >/dev/null
  closed; start; pad; if ! adb shell run-as $W cat files/lock.json | grep -q '"s"'; then echo "nu e niciun PIN"; false; fi
  json _phones 'x.length===1'; json _family 'x.some(r=>r.user_id==="u-ana")'; echo "Alarme înainte:"; pkg_alarms; [ -n "$(pkg_alarms)" ]
  files | grep -q 'app_webview/.*leveldb'; files | grep -q 'buzunar'
  [ "$(firebase)" = "$firebase0" ] # biblioteca Firebase nu a pornit nicio clipă; de aici fișierul ei dispare
  mark=$(log_size)
  ui tap "Am uitat PIN-ul"; ui tap "Șterge datele de pe telefon"; ui find "Apasă din nou: se șterge tot" >/dev/null; shot wipe-account
  ui tap "Apasă din nou: se șterge tot"
  for i in $(seq 20); do if [ -z "$(app_pid)" ]; then break; fi; sleep 1; done; background; shot wipe-closed
  if [ -n "$(app_pid)" ]; then echo "procesul e pornit din nou"; adb logcat -d -b events | grep 'am_proc_start.*ro.latimp.app' | tail -2; fi
  json _phones 'x.length===0'; json _family '!x.some(r=>r.user_id==="u-ana")' # nici pachetul familiei
  left=$(files); echo "Fișiere rămase: [$left]"; if grep -E 'buzunar|legacy|lock|remind|session|sync|latimp_widget|app_webview|fcm|NOTIFICATION' <<<"$left"; then echo "au rămas date"; false; fi
  left=$(pkg_alarms); if [ -n "$left" ]; then echo "au rămas alarme: $left"; false; fi
  adb shell dumpsys package $W | grep -m1 'POST_NOTIFICATIONS: granted' | tee >(cat >&2) | grep -q 'granted=false'
  notes_are ""
  adb shell cmd locale set-app-locales $W --locales ro-RO # ștearsă și ea
  on_home '^Nimic programat$'; not_home 'Dentist|Netflix|^Termen$'; shot widget-wiped
  # următoarea deschidere: goală, fără PIN, fără preluare
  start; ui find "Adaugă un termen" >/dev/null; ui absent "Introdu PIN-ul"; sleep 8; ui absent 'Dentist|Netflix|Enel|Vaccin' --re --all; shot empty-start; night empty-start-night "Adaugă un termen"
  if disk > state.tmp 2>/dev/null; then node -e 'const s=JSON.parse(require("fs").readFileSync("state.tmp","utf8"));if(s.items.length||s.acct)throw new Error("agenda nu e goală")'; fi; rm -f state.tmp
  sleep 15; json _phones 'x.length===0'
  lchk "(a=>{const d=a.findIndex(x=>x.m==='DELETE'&&x.p==='/rest/v1/fcm_tokens'&&x.s===204);return d>=0&&!a.slice(d).some(x=>x.p.endsWith('/register_fcm')||x.p.includes('user_state'))})(l.slice($mark))"
  rchk 'f("Netflix") && f("Dentist")' # ce era în cont a rămas în cont
  on_home '^Nimic programat$'
}
try wipe "ștergerea adevărată a datelor, cu cont"

wipe_no_account() {
  closed; start; ui find "Adaugă un termen" >/dev/null; more; new_pin
  home; start; pad; ui tap "Am uitat PIN-ul"; says '^Fără cont, PIN-ul nu poate fi resetat'; ui absent "Trimite codul"; shot forgot-no-account
  ui tap "Șterge datele de pe telefon"; ui find "Apasă din nou: se șterge tot" >/dev/null; shot wipe-sure; night wipe-night "Apasă din nou"
  back; unlock
}
try wipe_no_account "fără cont: doar ștergerea, la a doua apăsare"

finger() {
  local i; adb shell locksettings set-pin 1111
  adb shell am start -a android.settings.FINGERPRINT_ENROLL; sleep 4; shot finger-1; ui texts || true
  adb shell input text 1111; adb shell input keyevent 66; sleep 4; shot finger-2; ui texts || true
  for i in $(seq 30); do
    if adb shell dumpsys fingerprint | grep -qE '"count":[1-9]'; then break; fi
    if ! ui tap '^(I agree|I AGREE|Agree|More|MORE|Next|NEXT|Start|START|Continue|CONTINUE|Yes, I.m in|Got it)$' --re --once 2>/dev/null; then adb emu finger touch 1; sleep 1; adb emu finger remove; fi
    sleep 1; if [ $((i % 6)) = 0 ]; then shot finger-3-$i; ui texts || true; fi
  done
  shot finger-4; adb shell dumpsys fingerprint | head -40; adb shell dumpsys fingerprint | grep -qE '"count":[1-9]'
  home; home; closed; start; unlock; more; ui tap "Deblocare cu amprenta sau fața"; ui find "Deblochează LaTimp" >/dev/null; shot finger-prompt
  adb emu finger touch 1; sleep 1; adb emu finger remove; gone "Deblochează LaTimp"; sleep 2; adb shell run-as $W cat files/lock.json | grep -q '"b":true'; shot rows-finger
  home; start; ui find "Deblochează LaTimp" >/dev/null; covered; shot finger-pad
  adb emu finger touch 1; sleep 1; adb emu finger remove; gone "Introdu PIN-ul"; ui find "Schimbă PIN-ul" >/dev/null
  # trei refuzuri: rămâne PIN-ul
  home; start; ui find "Deblochează LaTimp" >/dev/null
  for i in 1 2 3; do adb emu finger touch 2; sleep 1; adb emu finger remove; sleep 1; done
  gone "Deblochează LaTimp"; says '^Nu am putut verifica\. Scrie PIN-ul\.$'; covered; shot finger-refused
  # renunțare, apoi din nou din tastă; ieșire și întoarcere cu fereastra deschisă
  ui tap 'Amprentă sau' --has; ui tap "Folosește PIN-ul"; gone "Deblochează LaTimp"; pad; covered
  ui tap 'Amprentă sau' --has; ui find "Deblochează LaTimp" >/dev/null; home; start; sleep 3; shot finger-return; covered
  ui absent "Nu am putut verifica. Scrie PIN-ul." # fereastra a închis-o Android la ieșire
  if ui tap "Folosește PIN-ul" --once 2>/dev/null; then sleep 1; fi
  pin 1234; gone "Introdu PIN-ul"
}
try finger "amprenta adevărată a emulatorului"

. .github/android-family.sh

firebase_end() { left=$(files); if grep PersistedInstallation <<<"$left"; then echo "aplicația a pornit biblioteca Firebase după ștergere"; false; fi; gate; }
try firebase_end "sfârșitul: Firebase neatins, fără ANR sau crash"
if [ -n "$PASI" ]; then echo "PROBĂ PARȚIALĂ: doar pașii /$PASI/, $ran la număr"; fi
if [ $ran = 0 ]; then echo "niciun pas nu se potrivește cu /$PASI/"; false; fi
echo "Pași picați: ${failed[*]:-niciunul}"
trap - ERR
[ ${#failed[@]} = 0 ]
