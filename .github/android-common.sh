#!/bin/bash
# Bucățile comune ale probelor pe emulator (android-shots.sh, android-lock.sh, android-first.sh); se încarcă din ele, cu `set -eE` pornit deja.
kotlin_apk=$(ls "$PWD"/app-debug.apk 2>/dev/null || ls "$PWD"/*.apk | grep -v latimp.apk | head -1)

# Nicio rulare pe emulator nu vorbește cu producția: APK-ul are serverul fals (-PsbUrl) și nu are adresa reală,
# iar aplicația veche (care o are) rulează doar fără rețea.
FAKE_PORT=8799; FAKE=http://127.0.0.1:$FAKE_PORT
unzip -p "$kotlin_apk" '*.dex' | grep -aq "http://10.0.2.2:$FAKE_PORT" || { echo "APK-ul nu e compilat pentru serverul fals"; exit 1; }
if unzip -p "$kotlin_apk" | grep -aq 'jzcwmucmxxedvwbtzrvp'; then echo "APK-ul are adresa de producție"; exit 1; fi
node android/tools/fake-supabase.mjs $FAKE_PORT & fake_pid=$!
trap 'kill $fake_pid' EXIT
step() { STEP="$*"; echo "=== [minutul $((SECONDS / 60))] $STEP"; }
# la eșec: pasul, ecranul și ce știe telefonul despre alarme și notificări (fail-*.txt, în artefactul „capturi”)
# FAIL: începutul numelor; proba cu mai mulți pași independenți îl schimbă la fiecare
FAIL=fail; rm -f diag.step
diag() {
  if [ "$(cat diag.step 2>/dev/null)" = "$STEP" ]; then return 0; fi; echo "$STEP" > diag.step # trap-ul vine din fiecare funcție prin care trece eșecul
  echo "PICAT la pasul: $STEP; ora telefonului: $(adb shell date)"
  adb exec-out screencap -p > $FAIL.png || true
  adb shell dumpsys alarm > $FAIL-alarm.txt || true; adb shell dumpsys notification --noredact > $FAIL-notification.txt || true
  adb shell run-as ro.latimp.app cat files/remind.json > $FAIL-remind.txt || true; curl -s $FAKE/_reminders > $FAIL-reminders.txt || true
  adb logcat -d -b events | grep -E ' wm_.*ro\.latimp\.app|am_(proc_start|proc_died|kill|crash|anr).*ro\.latimp\.app' | tail -40 || true # pornirile, închiderile și refacerile ecranului
  adb shell dumpsys window > $FAIL-window.txt || true; adb shell dumpsys appwidget > $FAIL-appwidget.txt || true
  ui texts > $FAIL-ui.txt || true
  adb logcat -d -t 80 | tail -80; curl -s $FAKE/_log
}
trap 'diag >&2' ERR # pe stderr: verificarea picată poate avea ieșirea spre /dev/null, iar trap-ul o moștenește
for i in $(seq 20); do curl -sf $FAKE/_log >/dev/null && break; sleep 0.5; done
net() { adb shell svc wifi $1; adb shell svc data $1; }
offline() { net disable; for i in $(seq 30); do is_offline && return 0; sleep 1; done; echo "rețeaua nu s-a oprit"; return 1; }
is_offline() { adb shell dumpsys connectivity | grep -q 'Active default network: none'; }
online() { net enable; for i in $(seq 30); do adb shell dumpsys connectivity | grep -qE 'Active default network: [0-9]+' && return 0; sleep 1; done; echo "rețeaua nu a revenit"; return 1; }
disk() { adb shell run-as ro.latimp.app cat files/buzunar.v2.json; }
# chk <expresie JS cu `s` = starea de pe disc și `f(n)` = elementul cu numele n>: așteaptă până la 10 s, apoi cade
js='const s=JSON.parse(require("fs").readFileSync(0,"utf8"));const f=n=>s.items.find(x=>x.n===n);process.exit((eval(process.argv[1]))?0:1)'
chk() { for i in $(seq 10); do disk | node -e "$js" "$1" && return 0; sleep 1; done; echo "VERIFICARE PICATĂ: $1"; disk; return 1; }
# rchk: la fel, pe rândul de pe serverul fals (`s` = agenda din rând, `rev` = versiunea)
rchk() { for i in $(seq 15); do curl -s $FAKE/_row | node -e 'const r=JSON.parse(require("fs").readFileSync(0,"utf8"));const s=r.state,rev=r.rev;const f=n=>s.items.find(x=>x.n===n);process.exit((eval(process.argv[1]))?0:1)' "$1" && return 0; sleep 1; done; echo "VERIFICARE PE SERVER PICATĂ: $1"; curl -s $FAKE/_row; return 1; }
# lchk: la fel, pe jurnalul cererilor (`l` = [{m,p,s,t,fam}])
lchk() { for i in $(seq 10); do curl -s $FAKE/_log | node -e 'const l=JSON.parse(require("fs").readFileSync(0,"utf8"));process.exit((eval(process.argv[1]))?0:1)' "$1" && return 0; sleep 1; done; echo "VERIFICARE ÎN JURNAL PICATĂ: $1"; curl -s $FAKE/_log; return 1; }
# armed: ora (în secunde) la care e pusă alarma memento-urilor; mai multe alarme = mai multe numere
armed() { adb shell dumpsys alarm | node -e 'const a=new Map([...require("fs").readFileSync(0,"utf8").matchAll(/Alarm\{(\S+) type \d+ origWhen (\d+) [^\n]*\n\s*tag=\*walarm\*:ro\.latimp\.app\.REMIND/g)].map(m=>[m[1],Math.round(m[2]/1000)]));console.log([...a.values()].join(" "))'; }
ts() { for t in $1; do date -ud "@$t" "+%F %T UTC"; done; }
# alarm_at <secunde> [încercări]: o singură alarmă, exact la ora asta, și după ce se termină o refacere începută
alarm_at() {
  local got; for i in $(seq ${2:-30}); do got=$(armed); if [ "$got" = "$1" ]; then sleep 2; got=$(armed); if [ "$got" = "$1" ]; then return 0; fi; fi; sleep 1; done
  echo "ALARMA: așteptam una singură la $(ts $1), am găsit [$(ts "$got")]"; return 1
}
phone_now() { adb shell date +%s | tr -d '\r'; }
app_pid() { adb shell pidof ro.latimp.app | tr -d '\r' || true; }
# închisă ca de Android când are nevoie de memorie. Nu force-stop: acela oprește și alarmele. `am kill` nu atinge un receptor care încă lucrează, deci după el și treaba din fundal e gata
closed() { adb shell input keyevent 3; for i in $(seq 40); do adb shell am kill ro.latimp.app; sleep 0.5; [ -n "$(app_pid)" ] || return 0; done; echo "aplicația nu s-a închis"; return 1; }
# notes: notificările aplicației aflate acum pe telefon, câte una pe rând: „titlu: text”; fără capul de grup pe care îl adaugă Android singur de la două în sus
notes() { (set -o pipefail; adb shell dumpsys notification --noredact | node -e '
const x=require("fs").readFileSync(0,"utf8");if(!/Current Notification Manager state/.test(x)){console.error("dumpsys notification nu a răspuns");process.exit(1)}
const l=new Map(x.split("NotificationRecord(").slice(1).filter(r=>/^\S+ pkg=ro\.latimp\.app /.test(r)&&!/ key=\S+\|ranker_group\|/.test(r)).map(r=>[(r.match(/ key=(\S+?):? /)||[])[1],["title","text"].map(k=>(r.match(new RegExp("android\\."+k+"=\\w+ \\((.*)\\)\\s*$","m"))||[])[1]).join(": ")]));
for(const v of l.values())console.log(v)' | LC_ALL=C sort); }
notes_are() { local got; got=$(notes) || return 1; if [ "$got" != "$1" ]; then echo "NOTIFICĂRI: așteptam [$1], am găsit [$got]"; return 1; fi; }
# woken: ultima pornire a procesului, după jurnalul lui Android, a făcut-o receptorul memento-urilor (nu un ecran, nu altă componentă)
woken() { local l; l=$(adb logcat -d -b events | grep 'am_proc_start.*,ro\.latimp\.app,' | tail -1 | tr -d '\r'); echo "Pornit de: ${l#*: }"; if [[ "$l" != *",broadcast,{ro.latimp.app/ro.latimp.app.remind.ReminderReceiver}"* ]]; then echo "PROCESUL NU A FOST PORNIT DE ALARMĂ SAU DE REPORNIRE: [$l]"; return 1; fi; }
# Doze poate amâna o alarmă inexactă până la o oră; proba nu are ce învăța din așteptare, deci îl oprește (adb documentat pentru teste) și ține ecranul aprins. Întârzierea rămâne de văzut pe un telefon adevărat.
awake() { adb shell dumpsys deviceidle disable all; adb shell svc power stayon true; adb shell wm dismiss-keyguard; }
# rings_at <secunde> <titlu> <text>: cu aplicația închisă și ora aproape de memento, alarma adevărată aduce exact această notificare, nu înainte de ora ei
rings_at() {
  local before now=; alarm_at $1; before=$(notes)
  if grep -qF "$2: " <<<"$before"; then echo "„$2” era deja arătat înainte de ora lui"; return 1; fi
  if [ -n "$(app_pid)" ]; then echo "aplicația nu mai e închisă înainte de alarmă"; return 1; fi
  if [ "$(phone_now)" -ge $1 ]; then echo "proba a mers prea încet: ora $(ts $1) a trecut înainte de verificare"; return 1; fi
  while [ "$(phone_now)" -lt $(($1 + 180)) ]; do now=$(notes); if [ "$now" != "$before" ]; then break; fi; sleep 2; done
  if [ "$now" != "$(printf '%s\n' "$before" "$2: $3" | sed '/^$/d' | LC_ALL=C sort)" ]; then echo "LA $(ts $1) așteptam „$2: $3” lângă [$before], am găsit [$now]"; return 1; fi
  if [ "$(phone_now)" -lt $1 ]; then echo "„$2” a venit înainte de ora lui"; return 1; fi
  woken
  echo "A sunat, cu aplicația închisă, pentru $(ts $1), văzut la $(ts "$(phone_now)"): $2: $3"
}
ui() { node android/tools/ui.mjs "$@"; }
hidekb() { adb shell dumpsys input_method | grep -q 'mInputShown=true' && adb shell input keyevent 4 || true; } # tastatura moale acoperă câmpurile și blochează derularea foii
# ln <true|false>: preferința acestui telefon; `nt.push`, care merge și în cont, nu se schimbă la oprire
ln() { for i in $(seq 10); do adb shell run-as ro.latimp.app cat shared_prefs/remind.xml | grep -q "name=\"ln\" value=\"$1\"" && return 0; sleep 1; done; echo "PREFERINȚA NU E $1"; return 1; }
stop_app() { adb shell am force-stop ro.latimp.app; }
fresh() { adb shell am force-stop ro.latimp.app; adb shell am start -n ro.latimp.app/.MainActivity; }
shot() { sleep 1; adb exec-out screencap -p > $1.png; }
# log_mark: semnul de la care `gate` citește jurnalul, în buffer-ul „system”, unde scrie Android și ANR-urile: numele unui pachet care nu există. Fără el, un jurnal rotit ar părea curat
log_mark() { adb logcat -G 16M; adb shell am force-stop latimp.proba.start; for i in $(seq 10); do if marked; then return 0; fi; sleep 1; done; echo "semnul nu a ajuns în jurnal"; return 1; }
marked() { [ "$(adb logcat -d -b system | grep -c 'latimp\.proba\.start')" -gt 0 ]; }
# calm: fără animații și fără dialogurile „nu răspunde” ale lansatorului peste aplicație; jurnal destul de lung pentru toată proba
calm() {
  log_mark; adb shell settings put global hide_error_dialogs 1; awake
  for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 0; done
}
# night <nume> <text de pe ecran>: același ecran pe tema întunecată, apoi înapoi pe zi
night() { adb shell cmd uimode night yes; sleep 4; ui find "$2" --has >/dev/null; adb exec-out screencap -p > $1.png; adb shell cmd uimode night no; sleep 3; }
# put '<expresie JS care schimbă s>': starea de pe disc, cu aplicația oprită
put() { stop_app; disk | write_state "$1"; }
# write_state '<expresie JS care schimbă s>': agenda de la intrare, schimbată, pe disc; `d(n)` = data de peste n zile
write_state() { node -e 'const d=n=>new Date(Date.now()+n*864e5).toISOString().slice(0,10),s=JSON.parse(require("fs").readFileSync(0,"utf8"));eval(process.argv[1]);process.stdout.write(JSON.stringify(s))' "$1" > put.tmp; adb push put.tmp /data/local/tmp/put.json >/dev/null; adb shell "run-as ro.latimp.app sh -c 'mkdir -p files && cat /data/local/tmp/put.json > files/buzunar.v2.json'"; rm put.tmp; }
# json <cale> <expresie JS cu `x`>: la fel ca lchk, pe orice listă a serverului fals
json() { for i in $(seq 30); do curl -s $FAKE/$1 | node -e 'const x=JSON.parse(require("fs").readFileSync(0,"utf8"));process.exit((eval(process.argv[1]))?0:1)' "$2" && return 0; sleep 1; done; echo "VERIFICARE PICATĂ în $1: $2"; curl -s $FAKE/$1; return 1; }
# clock <secunde>: aceeași oră la serverul fals (programul trimis se face după antetul lui `Date`) și pe telefon; aplicația, închisă, află de la Android
clock() {
  curl -sf -X POST $FAKE/_clock -d "{\"now\":$1}" >/dev/null
  adb shell su 0 date -u "@$1" >/dev/null
  local d=$(($(phone_now) - $1)); if [ $d -lt 0 ] || [ $d -gt 10 ]; then echo "ora telefonului nu s-a mutat: diferență $d s"; return 1; fi
  for i in $(seq 40); do if [ -n "$(app_pid)" ]; then return 0; fi; sleep 0.5; done; echo "schimbarea orei nu a ajuns la aplicație"; return 1
}
rings() { closed; clock $(($1 - 60)); closed; rings_at "$@"; } # la fel, cu ora mutată la un minut înainte
gate() { # Poarta: ANR sau crash al LaTimp pică jobul (hide_error_dialogs ascunde dialogurile, nu logcat-ul)
  local log anr fatal; marked || { echo "Poarta logcat: jurnalul nu mai ajunge până la începutul probei"; return 1; }; log=$(adb logcat -d -b main,crash,system)
  anr=$(echo "$log" | grep -E "ANR in ro\.latimp\.app" || true)
  fatal=$(echo "$log" | grep -A4 "FATAL EXCEPTION" | grep -E "Process: ro\.latimp\.app" || true)
  echo "Poarta logcat: ANR=[$anr] FATAL=[$fatal]"
  if [ -n "$anr$fatal" ]; then echo "$log" | grep -E "ANR in ro\.latimp\.app|FATAL EXCEPTION|Process: ro\.latimp\.app" | head -20; return 1; fi
  echo "Poarta logcat: curat"
}
# old_app: aplicația Capacitor de test (debuggable, aceeași cheie), pornită fără rețea, cu DevTools pe portul 9222
old_app() {
  gh release download ota-latest -p latimp.apk -R "$GITHUB_REPOSITORY" --clobber
  # Amprenta cheii de semnare a ambelor APK-uri (diagnostic: actualizarea cere aceeași cheie)
  for a in latimp.apk "$kotlin_apk"; do [ -f "$a" ] && "$(ls -d "$ANDROID_HOME"/build-tools/*/ | tail -1)apksigner" verify --print-certs "$a" | grep 'SHA-256'; done || true
  offline # aplicația veche are adresa de producție: fără rețea verificată nu pornește
  adb install latimp.apk
  adb shell pm grant ro.latimp.app android.permission.POST_NOTIFICATIONS # ca la cine primea memento-uri; trece peste actualizare
  adb shell am start -n ro.latimp.app/.MainActivity
  for i in $(seq 60); do pid=$(adb shell pidof ro.latimp.app | tr -d '\r') && [ -n "$pid" ] && break; sleep 1; done
  adb forward tcp:9222 localabstract:webview_devtools_remote_$pid
}
# fișierul instalării Firebase, oriunde l-ar ține biblioteca; aplicația veche l-a scris (înregistrarea cerută de seed-webview.mjs, fără rețea), deci verificarea de la sfârșit are ce compara
firebase() { adb shell "run-as ro.latimp.app find . -name 'PersistedInstallation*' -type f -exec md5sum {} +"; }
# old_firebase: ce a lăsat aplicația veche pentru biblioteca Firebase; la sfârșitul probei trebuie să fie la fel (`firebase0`)
old_firebase() {
  # o setare Firebase lăsată de aplicația veche: cu ea, biblioteca ar cere singură un token adevărat la prima pornire a celei noi
  echo '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><boolean name="auto_init" value="true" /></map>' > init.tmp
  adb push init.tmp /data/local/tmp/init.xml >/dev/null; rm init.tmp
  adb shell "run-as ro.latimp.app sh -c 'mkdir -p shared_prefs && cat /data/local/tmp/init.xml > shared_prefs/com.google.firebase.messaging.xml'"
  firebase0=$(firebase); echo "Instalarea Firebase a aplicației vechi: $firebase0"
  if [ -z "$firebase0" ]; then echo "aplicația veche nu a scris fișierul Firebase"; adb shell run-as ro.latimp.app find . -type f | grep -v app_webview; exit 1; fi
}

# Pentru probele cu pași independenți (3c, 4b): unul picat își lasă diagnosticul (fail-<pas>*), proba merge mai departe și iese cu eroare la sfârșit (`verdict`, ultima comandă)
failed=() ran=0
# try <funcție> <ce dovedește>: `set -e` rămâne pornit înăuntru, deci nu merge în `if` sau `||`
try() {
  if [[ ! $1 =~ ${PASI:-.} ]]; then return 0; fi # rulare parțială, cerută din „pasi”
  ran=$((ran + 1)); FAIL=fail-$1; step "$1: $2"; set +e; trap - ERR
  (set -eE; trap 'diag >&2' ERR; "$1"); local rc=$?
  set -e; trap 'diag >&2' ERR; FAIL=fail
  if [ $rc = 0 ]; then echo "=== BUN: $1"; else failed+=("$1"); echo "=== PICAT: $1"; fi
}
verdict() {
  if [ -n "$PASI" ]; then echo "PROBĂ PARȚIALĂ: doar pașii /$PASI/, $ran la număr"; fi
  if [ $ran = 0 ]; then echo "niciun pas nu se potrivește cu /$PASI/"; false; fi
  echo "Pași picați: ${failed[*]:-niciunul}"
  trap - ERR
  [ ${#failed[@]} = 0 ]
}

W=ro.latimp.app
# app_files <dosar>: toate fișierele aplicației, copiate aici; căutarea pe telefon nu e de încredere (grep-ul lui a picat cu „Segmentation fault”, iar o listă goală ar fi părut curată)
app_files() {
  local n; rm -rf "$1"; mkdir "$1"; n=$(adb shell "run-as $W find . -type f" | grep -c .); adb exec-out "run-as $W tar cf - ." | tar xf - -C "$1"
  echo "Fișierele aplicației: $n pe telefon, $(find "$1" -type f | wc -l) copiate"; [ "$n" -gt 5 ]; [ "$(find "$1" -type f | wc -l)" = "$n" ]
}
# turn <1|0>: culcat sau drept; pică dacă ecranul nu s-a rotit cu adevărat
turn() {
  local want=1080x2400; if [ $1 = 1 ]; then want=2400x1080; fi; adb shell wm user-rotation lock $1
  for i in $(seq 15); do if [ "$(adb shell dumpsys window displays | grep -c "cur=$want")" -gt 0 ]; then sleep 3; return 0; fi; sleep 1; done
  echo "ecranul nu s-a rotit la $want"; adb shell dumpsys window displays | grep cur=; return 1
}
home() { adb shell input keyevent 3; sleep 1; }
back() { adb shell input keyevent 4; sleep 1; }
start() { adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $W/.MainActivity >/dev/null; } # ca din lansator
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
    ui edit $1 >/dev/null; adb shell input keyevent 123 $(printf '67 %.0s' {1..40}); adb shell input text "${2// /%s}"; sleep 1
    got=$(ui edit $1 --text); if [ "$got" = "$2" ]; then return 0; fi; echo "scris „$2”, citit „$got”"
  done; return 1
}
log_size() { curl -s $FAKE/_log | node -e 'console.log(JSON.parse(require("fs").readFileSync(0,"utf8")).length)'; }
more() { ui tap "Mai mult" --last >/dev/null; sleep 1; for i in 1 2 3; do adb shell input swipe 540 1700 540 600 300; done; sleep 1; }
new_pin() { ui tap "Blocare cu PIN"; ui find "Alege un PIN de 4 cifre" >/dev/null; pin 1234; ui find "Scrie din nou PIN-ul" >/dev/null; pin 1234; gone "Scrie din nou PIN-ul"; }
D() { date -d "+$1 days" +%F; }
sees() { ui find "$1" --has "${@:2}" >/dev/null; }
# kb_top: unde începe tastatura
kb_top() {
  local top; adb shell dumpsys window | tr -d '\r' > window.tmp
  top=$(grep -E 'ime' window.tmp | grep -oE 'rame=\[0,[0-9]+\]\[1080,[0-9]+\],? m?[vV]isible=true' | grep -oE '^rame=\[0,[0-9]+' | grep -oE '[0-9]+$' | sort -rn | head -1); [ -n "$top" ] || { grep -iE 'ime|InputMethod' window.tmp | head -40 >&2; return 1; }
  echo "$top"
}
snap() { # ultima imagine a ecranului păstrată de sistem pentru Recente
  local id; sleep 3; id=$(adb shell dumpsys activity recents | grep -oE 'Task\{[^}]*#[0-9]+[^}]*ro\.latimp\.app' | grep -oE '#[0-9]+' | tr -d '#' | sort -n | tail -1) # lista le ține și pe cele închise cu forța
  adb shell su 0 ls /data/system_ce/0/snapshots | grep -qx "$id.jpg" || { echo "nu e imaginea $id"; adb shell su 0 ls -la /data/system_ce/0/snapshots; return 1; }
  adb exec-out su 0 cat /data/system_ce/0/snapshots/$id.jpg > snap.jpg; ffmpeg -v error -y -i snap.jpg $1.png; rm snap.jpg
}
months=(ian feb mar apr mai iun iul aug sept oct nov dec)
short() { echo "$((10#${1:8:2})) ${months[10#${1:5:2} - 1]}"; }
# Comune probelor care pornesc de la o instalare curată (4b, 4c, 5a)
# seed '<expresie JS care schimbă s>': aplicația oprită, fără PIN, cu agenda asta; `s.nt.ask` e pus, deci întrebarea despre notificări nu vine decât dacă pasul îl golește
seed() { stop_app; adb shell run-as $W rm -f files/lock.json files/lock-tries.json; echo '{"onb":true,"items":[],"cars":[],"nt":{"d":7,"h":"09:00","ask":"x"},"at":5}' | write_state "$1"; start; }
# nothing_saved: niciun termen și nicio mașină pe disc (fișierul poate să nu existe încă)
nothing_saved() {
  local s; adb shell run-as $W pwd | grep -q $W; s=$(adb shell "run-as $W sh -c 'if [ -f files/buzunar.v2.json ]; then cat files/buzunar.v2.json; else echo {}; fi'")
  node -e 'const s=JSON.parse(process.argv[1]),n=(s.items??[]).length+(s.cars??[]).length;if(n){console.log("s-a scris ceva: "+JSON.stringify([s.items,s.cars]));process.exit(1)}' "$s"
}
look() { shot $1; night $1-night "$2"; } # zi și noapte
up() { adb shell input swipe 540 1700 540 ${1:-900} 600; sleep 1; }
# above <y> <text>…: fiecare stă întreg deasupra lui <y>; over_kb: deasupra tastaturii deschise. Mesajele scurte cer marginea tastaturii dinainte
above() { local t b; for t in "${@:2}"; do b=$(ui find "$t" --box); echo "tastatura începe la $1; „$t”: $b"; [ "${b##* }" -le "$1" ]; done; }
over_kb() { kb; sleep 1; above "$(kb_top)" "$@"; }
fill() { # fill <numele câmpului> <text>: ca `write`, dar câmpul se caută după nume
  local i got; for i in 1 2 3; do ui tap "$1" --scroll; adb shell input keyevent 123 $(printf '67 %.0s' {1..25}); adb shell input text "${2// /%s}"; sleep 1; got=$(ui edit last --text); if [ "$got" = "$2" ]; then return 0; fi; echo "scris „$2”, citit „$got”"; done; return 1
}
open_form() { ui more "$1" --last ${TALL:---tall}; ui tap "Editează"; ui find "Pas nou" --scroll >/dev/null; }
post() { curl -sf -X POST $FAKE/$1 -d "$2" >/dev/null; }
account() { post _user "{\"id\":\"$1\",\"email\":\"$2\"}"; }
# login <adresa>: din foaia contului deschisă până la sfârșitul conectării
login() {
  write 1 $1; hidekb; if ! ui find "Am cel puțin 16 ani" --has --checked --once >/dev/null 2>&1; then ui tap "Am cel puțin 16 ani" --has --scroll; fi; ui tap "Trimite e-mailul" --scroll
  ui find "Verifică e-mailul" >/dev/null; write 1 12345678; hidekb; ui tap "Conectează-te" --scroll
}
# sized <densitate|reset> <mărimea textului> <ce se face>: 1080 px la 540 dpi = 320 dp
sized() { adb shell wm density $1; adb shell settings put system font_scale $2; sleep 3; "${@:3}"; }
plain() { adb shell wm density reset; adb shell settings put system font_scale 1.0; sleep 3; }
