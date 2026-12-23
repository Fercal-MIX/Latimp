#!/bin/bash
# Rulează în emulator: proba de preluare peste aplicația Capacitor reală (import.json, import.png), apoi zi.png și noapte.png.
set -e
kotlin_apk=$(ls "$PWD"/app-debug.apk 2>/dev/null || ls "$PWD"/*.apk | grep -v latimp.apk | head -1)

# Nicio rulare pe emulator nu vorbește cu producția: APK-ul are serverul fals (-PsbUrl) și nu are adresa reală,
# iar aplicația veche (care o are) rulează doar fără rețea.
FAKE_PORT=8799; FAKE=http://127.0.0.1:$FAKE_PORT
unzip -p "$kotlin_apk" '*.dex' | grep -aq "http://10.0.2.2:$FAKE_PORT" || { echo "APK-ul nu e compilat pentru serverul fals"; exit 1; }
if unzip -p "$kotlin_apk" | grep -aq 'jzcwmucmxxedvwbtzrvp'; then echo "APK-ul are adresa de producție"; exit 1; fi
node android/tools/fake-supabase.mjs $FAKE_PORT & fake_pid=$!
trap 'kill $fake_pid' EXIT
STEP="1-11 (vezi rândurile de mai sus)"; step() { STEP="$*"; echo "=== [minutul $((SECONDS / 60))] $STEP"; }
# la eșec: pasul, ecranul și ce știe telefonul despre alarme și notificări (fail-*.txt, în artefactul „capturi”)
diag() {
  echo "PICAT la pasul: $STEP; ora telefonului: $(adb shell date)"
  adb exec-out screencap -p > fail.png || true
  adb shell dumpsys alarm > fail-alarm.txt || true; adb shell dumpsys notification --noredact > fail-notification.txt || true
  adb shell run-as ro.latimp.app cat files/remind.json > fail-remind.txt || true; curl -s $FAKE/_reminders > fail-reminders.txt || true
  adb logcat -d -t 80 | tail -80; curl -s $FAKE/_log
}
trap diag ERR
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
refreshed_once='l.filter(x=>x.p==="/auth/v1/token").length===1 && l.filter(x=>x.p==="/auth/v1/token"&&x.s===200).length===1'

# 1. Aplicația Capacitor de test (debuggable, aceeași cheie), cu date semănate în localStorage
gh release download ota-latest -p latimp.apk -R "$GITHUB_REPOSITORY" --clobber
# Amprenta cheii de semnare a ambelor APK-uri (diagnostic: actualizarea cere aceeași cheie)
for a in latimp.apk "$kotlin_apk"; do [ -f "$a" ] && "$(ls -d "$ANDROID_HOME"/build-tools/*/ | tail -1)apksigner" verify --print-certs "$a" | grep 'SHA-256'; done || true
offline # aplicația veche are adresa de producție: fără rețea verificată nu pornește
adb install latimp.apk
adb shell am start -n ro.latimp.app/.MainActivity
for i in $(seq 60); do pid=$(adb shell pidof ro.latimp.app | tr -d '\r') && [ -n "$pid" ] && break; sleep 1; done
adb forward tcp:9222 localabstract:webview_devtools_remote_$pid
# DevTools a expirat o dată: până la 3 încercări
for t in 1 2 3; do node android/tools/seed-webview.mjs 9222 $FAKE && break; [ $t = 3 ] && exit 1; sleep 5; done
sleep 3 # lasă WebView-ul să scrie pe disc înainte de oprire
adb shell am force-stop ro.latimp.app
adb forward --remove tcp:9222
# o setare Firebase lăsată de aplicația veche: cu ea, biblioteca ar cere singură un token adevărat la prima pornire a celei noi
echo '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><boolean name="auto_init" value="true" /></map>' > init.tmp
adb push init.tmp /data/local/tmp/init.xml >/dev/null; rm init.tmp
adb shell "run-as ro.latimp.app sh -c 'mkdir -p shared_prefs && cat /data/local/tmp/init.xml > shared_prefs/com.google.firebase.messaging.xml'"
firebase() { adb shell "run-as ro.latimp.app sh -c 'cat files/PersistedInstallation* 2>/dev/null | md5sum'"; } # scris de bibliotecă înainte de orice cerere spre Firebase
firebase0=$(firebase)
is_offline || { echo "rețeaua a revenit cât rula aplicația veche"; exit 1; }

# 2. Aplicația Kotlin peste ea (actualizare), preia datele la prima pornire
adb install -r "$kotlin_apk"
online # aplicația veche e înlocuită; de aici doar APK-ul cu serverul fals
adb logcat -c # poarta de la final (ANR/crash LaTimp) numără doar de aici, nu faza de semănare Capacitor
adb shell cmd locale set-app-locales ro.latimp.app --locales ro-RO # Agenda în română, ca referința
adb shell am start -n ro.latimp.app/.MainActivity
sleep 8
adb shell run-as ro.latimp.app cat files/buzunar.v2.json > import.json
adb exec-out screencap -p > import.png
cat import.json
grep -q Netflix import.json
# cheile care nu țin de agendă ajung și ele în copia de siguranță
adb shell run-as ro.latimp.app cat files/legacy-localstorage.json | grep -q latimp.proba
# 3b: notificările pornite în aplicația veche rămân pornite, fără nicio apăsare: o singură alarmă a memento-urilor
first=$(adb shell run-as ro.latimp.app cat files/remind.json | node -e 'const b=JSON.parse(require("fs").readFileSync(0,"utf8"));console.error("program:",b.zone,b.plan.length,"primul",b.plan[0].at,b.plan[0].title);console.log(Date.parse(b.plan[0].at)/1000)')
alarm_at "$first"; echo "Alarma după actualizare, fără nicio apăsare: $(ts "$first")"
adb shell run-as ro.latimp.app cat shared_prefs/com.google.firebase.messaging.xml | grep -q 'name="auto_init" value="false"'

# 2b. 3a, preluarea contului: tokenul expirat se reîmprospătează o singură dată, baza veche se preia,
# schimbarea din cont rămâne, iar termenul șters din cont rămâne șters (server, disc, ecran)
ui() { node android/tools/ui.mjs "$@"; }
# night <nume> <text de pe ecran>: același ecran pe tema întunecată, apoi înapoi pe zi
night() { adb shell cmd uimode night yes; sleep 4; ui find "$2" --has >/dev/null; adb exec-out screencap -p > $1.png; adb shell cmd uimode night no; sleep 3; }
hidekb() { adb shell dumpsys input_method | grep -q 'mInputShown=true' && adb shell input keyevent 4 || true; } # tastatura moale acoperă câmpurile și blochează derularea foii
fresh() { adb shell am force-stop ro.latimp.app; adb shell am start -n ro.latimp.app/.MainActivity; }
# Prezent / absent în toată agenda, nu doar pe ecranul vizibil: prin căutarea aplicației.
search() { fresh; ui tap "Caută în aplicație"; ui edit 1; adb shell input text "${1// /%s}"; hidekb; }
found() { search "${1%??}"; ui find "$1" >/dev/null; } # fără ultimele două litere, ca titlul întreg să fie doar în rezultat
missing() { search "$1"; ui find "Nimic găsit pentru „$1”." >/dev/null; }
rchk 'rev>5 && f("Buletin nou") && !f("Buletin") && !f("Pasaport") && f("Netflix") && !("fam" in s)'
chk 'f("Buletin nou") && !f("Buletin") && !f("Pasaport") && s.acct.e==="ana@test.ro" && s.fam.code==="PROBA-COD-FAMILIE"'
lchk "$refreshed_once"
adb shell run-as ro.latimp.app cat files/legacy-localstorage.json > legacy.tmp
grep -q latimp.proba legacy.tmp
if grep -qE 'refresh_token|rt-proba|latimp\.sbase' legacy.tmp; then echo "copia veche mai are sesiunea sau baza"; exit 1; fi
# prima folosire reală a Android Keystore: sesiunea e pe disc, fără token și fără adresă în clar
adb exec-out run-as ro.latimp.app cat files/session.bin > session.tmp
[ "$(stat -c %s session.tmp)" -gt 28 ]
curl -s $FAKE/_tokens | node -e 'const fs=require("fs");const b=fs.readFileSync("session.tmp","latin1");const t=JSON.parse(fs.readFileSync(0,"utf8"));const bad=[...t,"ana@test.ro","access_token"].filter(x=>b.includes(x));console.log("tokenuri cunoscute:",t.length,"găsite în clar în session.bin:",bad.length);process.exit(t.length>=3&&!bad.length?0:1)'
rm legacy.tmp session.tmp
# după oprire și repornire aplicația e tot conectată, fără altă reîmprospătare
gets=$(curl -s $FAKE/_log | node -e 'console.log(JSON.parse(require("fs").readFileSync(0,"utf8")).filter(x=>x.m==="GET"&&x.p==="/rest/v1/user_state"&&x.s===200).length)')
adb shell am force-stop ro.latimp.app
adb shell am start -n ro.latimp.app/.MainActivity
ui tap "Mai mult" --last
ui find "e-mail · ana@test.ro" --has --scroll >/dev/null
ui find "Copie salvată în cont" --has --scroll >/dev/null
lchk "l.filter(x=>x.m==='GET'&&x.p==='/rest/v1/user_state'&&x.s===200).length>$gets"
lchk "$refreshed_once"
found "Buletin nou"
missing Pasaport

# 10. 3a: contul și sincronizarea cu serverul fals
shot() { sleep 1; adb exec-out screencap -p > $1.png; }
add() { # add <nume>: abonament de 3 lei din „+”
  ui tap "Adaugă un termen"; ui tap "Abonament"; ui find "Nume" >/dev/null; sleep 1
  ui edit 1; adb shell input text $1; hidekb
  ui edit 2 --scroll; adb shell input text 3; hidekb
  ui tap "Salvează" --scroll
  chk "f('$1')"
}
onscreen() { fresh; ui find "$1" --has --scroll >/dev/null; }
# 11. 3b: Notificări. Proba întreagă a memento-urilor (alarma, notificarea) e separată; aici ecranul, bannerul, prima întrebare și cererea de permisiune.
adb shell pm grant ro.latimp.app android.permission.POST_NOTIFICATIONS # datele preluate au notificările pornite; permisiunea n-a fost dată niciodată pe emulator
# put '<expresie JS care schimbă s>': starea de pe disc, cu aplicația oprită
put() { adb shell am force-stop ro.latimp.app; disk | node -e 'const s=JSON.parse(require("fs").readFileSync(0,"utf8"));eval(process.argv[1]);process.stdout.write(JSON.stringify(s))' "$1" > put.tmp; adb push put.tmp /data/local/tmp/put.json >/dev/null; adb shell "run-as ro.latimp.app sh -c 'cat /data/local/tmp/put.json > files/buzunar.v2.json'"; rm put.tmp; }
# 12. 3b: memento-urile adevărate, cu aplicația închisă. Nimic nu cheamă aplicația direct: sună alarma lui Android, Android repornește, un deget atinge notificarea.
# Ora: automată oprită; proba o mută aproape de memento, iar ultimul minut trece singur. Mutarea trezește și ea aplicația (ACTION_TIME_CHANGED), de aceea se verifică înainte de oră că notificarea încă nu e.
gate() { # Poarta: ANR sau crash al LaTimp pică jobul (hide_error_dialogs ascunde dialogurile, nu logcat-ul)
  local log anr fatal; log=$(adb logcat -d -b main,crash,system)
  anr=$(echo "$log" | grep -E "ANR in ro\.latimp\.app" || true)
  fatal=$(echo "$log" | grep -A4 "FATAL EXCEPTION" | grep -E "Process: ro\.latimp\.app" || true)
  echo "Poarta logcat: ANR=[$anr] FATAL=[$fatal]"
  if [ -n "$anr$fatal" ]; then echo "$log" | grep -E "ANR in ro\.latimp\.app|FATAL EXCEPTION|Process: ro\.latimp\.app" | head -20; return 1; fi
  echo "Poarta logcat: curat"
}
phone_now() { adb shell date +%s | tr -d '\r'; }
app_pid() { adb shell pidof ro.latimp.app | tr -d '\r' || true; }
# închisă ca de Android când are nevoie de memorie. Nu force-stop: acela oprește și alarmele. `am kill` nu atinge un receptor care încă lucrează, deci după el și treaba din fundal e gata
closed() { adb shell input keyevent 3; for i in $(seq 40); do adb shell am kill ro.latimp.app; sleep 0.5; [ -n "$(app_pid)" ] || return 0; done; echo "aplicația nu s-a închis"; return 1; }
# clock <secunde>: aceeași oră la serverul fals (programul trimis se face după antetul lui `Date`) și pe telefon; aplicația, închisă, află de la Android
clock() {
  curl -sf -X POST $FAKE/_clock -d "{\"now\":$1}" >/dev/null
  adb shell su 0 date -u "@$1" >/dev/null
  local d=$(($(phone_now) - $1)); if [ $d -lt 0 ] || [ $d -gt 10 ]; then echo "ora telefonului nu s-a mutat: diferență $d s"; return 1; fi
  for i in $(seq 40); do if [ -n "$(app_pid)" ]; then return 0; fi; sleep 0.5; done; echo "schimbarea orei nu a ajuns la aplicație"; return 1
}
# notes: notificările aplicației aflate acum pe telefon, câte una pe rând: „titlu: text”
notes() { (set -o pipefail; adb shell dumpsys notification --noredact | node -e '
const x=require("fs").readFileSync(0,"utf8");if(!/Current Notification Manager state/.test(x)){console.error("dumpsys notification nu a răspuns");process.exit(1)}
const l=new Map(x.split("NotificationRecord(").slice(1).filter(r=>/^\S+ pkg=ro\.latimp\.app /.test(r)).map(r=>[(r.match(/ key=(\S+?):? /)||[])[1],["title","text"].map(k=>(r.match(new RegExp("android\\."+k+"=\\w+ \\((.*)\\)\\s*$","m"))||[])[1]).join(": ")]));
for(const v of l.values())console.log(v)' | LC_ALL=C sort); }
notes_are() { local got; got=$(notes) || return 1; if [ "$got" != "$1" ]; then echo "NOTIFICĂRI: așteptam [$1], am găsit [$got]"; return 1; fi; }
# woken: ultima pornire a procesului, după jurnalul lui Android, a făcut-o receptorul memento-urilor (nu un ecran, nu altă componentă)
woken() { local l; l=$(adb logcat -d -b events | grep 'am_proc_start.*,ro\.latimp\.app,' | tail -1 | tr -d '\r'); echo "Pornit de: ${l#*: }"; if [[ "$l" != *",broadcast,{ro.latimp.app/ro.latimp.app.remind.ReminderReceiver}"* ]]; then echo "PROCESUL NU A FOST PORNIT DE ALARMĂ SAU DE REPORNIRE: [$l]"; return 1; fi; }
# rings <secunde> <titlu> <text>: cu aplicația închisă, alarma adevărată aduce exact această notificare, nu înainte de ora ei
rings() {
  local before now=; closed; clock $(($1 - 60)); closed; alarm_at $1; before=$(notes)
  if grep -qF "$2: " <<<"$before"; then echo "„$2” era deja arătat înainte de ora lui"; return 1; fi
  if [ -n "$(app_pid)" ]; then echo "aplicația nu mai e închisă înainte de alarmă"; return 1; fi
  if [ "$(phone_now)" -ge $1 ]; then echo "proba a mers prea încet: ora $(ts $1) a trecut înainte de verificare"; return 1; fi
  while [ "$(phone_now)" -lt $(($1 + 180)) ]; do now=$(notes); if [ "$now" != "$before" ]; then break; fi; sleep 2; done
  if [ "$now" != "$(printf '%s\n' "$before" "$2: $3" | sed '/^$/d' | LC_ALL=C sort)" ]; then echo "LA $(ts $1) așteptam „$2: $3” lângă [$before], am găsit [$now]"; return 1; fi
  if [ "$(phone_now)" -lt $1 ]; then echo "„$2” a venit înainte de ora lui"; return 1; fi
  woken
  echo "A sunat, cu aplicația închisă, pentru $(ts $1), văzut la $(ts "$(phone_now)"): $2: $3"
}
# Doze poate amâna o alarmă inexactă până la o oră; proba nu are ce învăța din așteptare, deci îl oprește (adb documentat pentru teste) și ține ecranul aprins. Întârzierea rămâne de văzut pe un telefon adevărat.
awake() { adb shell dumpsys deviceidle disable all; adb shell svc power stayon true; adb shell wm dismiss-keyguard; }

for x in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $x 0; done; adb shell settings put global hide_error_dialogs 1; tz=x
step "12. Pregătirea: trei termene, notificările pornite, ora automată oprită"
adb shell settings put global auto_time 0; adb shell settings put global auto_time_zone 0
[ "$(adb shell settings get global auto_time | tr -d '\r')" = 0 ]
tz=$(adb shell getprop persist.sys.timezone | tr -d '\r'); day0=$(adb shell date +%F | tr -d '\r')
day() { date -ud "$day0 +$1 days" +%F; }
at9() { TZ=$tz date -d "$(day $1) 09:00" +%s; } # memento-ul zilei 0+n
months=(ian feb mar apr mai iun iul aug sept oct nov dec)
in7() { local d; d=$(day $1); echo "Termenul e în 7 zile, pe $((10#${d:8:2})) ${months[10#${d:5:2} - 1]}."; }
due() { echo "{id:'$1',g:'per',t:'prog',n:'$2',d:'$(day $3)'}"; } # cu 7 zile înainte sună în ziua n-7
awake
put "s.acct=null;s.np='';s.nh=[];s.nl=Date.now();Object.assign(s.nt,{d:7,h:'09:00',rep:false,day:false,wk:false,mr:false,push:true});s.items=[$(due sun1111 TermenSunat 8),$(due ste2222 TermenSters 9),$(due urm3333 TermenUrmator 10)]"
adb shell am start -n ro.latimp.app/.MainActivity
alarm_at $(at9 1)

step "12a. Repornirea telefonului: alarma e la loc, fără să deschidă cineva aplicația"
closed; alarm_at $(at9 1)
gate # repornirea golește logcat-ul
must_fail() { if "$@"; then echo "PROBA NU POATE PICA: $*"; return 1; else echo "PROBA PICĂ, cum trebuie: $*"; fi; }
adb shell su 0 pm disable ro.latimp.app/ro.latimp.app.remind.ReminderReceiver
sleep 20 # `pm disable` ajunge pe disc abia după vreo 10 s
boot=$(adb shell cat /proc/sys/kernel/random/boot_id | tr -d '\r')
adb reboot
up=; for i in $(seq 120); do
  up=$(timeout 15 adb shell 'cat /proc/sys/kernel/random/boot_id; getprop sys.boot_completed; am get-started-user-state 0' 2>/dev/null | tr -d '\r' | paste -sd' ' || true)
  if [[ "$up" == *" 1 RUNNING_UNLOCKED"* && "$up" != "$boot"* ]]; then break; fi; up=; sleep 2
done
if [ -z "$up" ]; then echo "telefonul nu a repornit până la deblocarea memoriei"; false; fi
echo "Repornit: $up, ora $(ts "$(phone_now)")"
awake
adb shell dumpsys package ro.latimp.app | grep -A3 disabledComponents
must_fail alarm_at $(at9 1) 60
adb logcat -d -b events | grep am_proc_start | grep latimp || echo "aplicația nu a fost pornită de nimic"
adb shell su 0 pm enable ro.latimp.app/ro.latimp.app.remind.ReminderReceiver
adb shell am start -n ro.latimp.app/.MainActivity
alarm_at $(at9 1)
closed
must_fail woken
echo "Alarma după repornire: $(ts "$(armed)")"

step "12b. Alarma sună cu aplicația închisă, iar atingerea notificării deschide termenul"
rings $(at9 1) TermenSunat "$(in7 8)"
adb shell cmd statusbar expand-notifications
ui find TermenSunat >/dev/null
shot remind-shade
ui tap TermenSunat
ui find "Nume sau titlu" >/dev/null
if [ "$(ui edit 1 --text)" != TermenSunat ]; then echo "atingerea nu a deschis TermenSunat în editare"; false; fi
hidekb; shot remind-tap
notes_are ""

step "12c. Termenul șters nu mai sună; cel de după el sună"
fresh
alarm_at $(at9 2) # până aici era la rând
closed; clock $(($(at9 2) + 600)); closed; alarm_at $(at9 3)
must_fail notes_are ""
echo "PROBA DE EȘEC: gata"; trap - ERR; exit 0
echo "Tăcere după ora termenului șters: $(ts "$(phone_now)")"
rings $(at9 3) TermenUrmator "$(in7 10)"

step "12d. Cu cont: programul ajunge la server, dar telefonul sună singur cât serverul nu trimite"
# json <cale> <expresie JS cu `x`>: la fel ca lchk, pe orice listă a serverului fals
json() { for i in $(seq 30); do curl -s $FAKE/$1 | node -e 'const x=JSON.parse(require("fs").readFileSync(0,"utf8"));process.exit((eval(process.argv[1]))?0:1)' "$2" && return 0; sleep 1; done; echo "VERIFICARE PICATĂ în $1: $2"; curl -s $FAKE/$1; return 1; }
sent() { echo "{at:$1000,title:'$2',body:'$3',tag:'lt-$1000~$4~g',mail:false}"; }
closed; clock $(($(at9 3) + 39600)); online
put "s.acct={p:'email',e:'ana@test.ro',n:'',at:Date.now(),v:true};s.items=[$(due srv4444 TermenServer 11),$(due loc5555 TermenLocal 12)]"
adb shell am start -n ro.latimp.app/.MainActivity
# de la ora lui TermenServer încolo (rândurile mai vechi, trimise deja, sunt ale agendei de dinainte)
plan="JSON.stringify(x.filter(r=>Date.parse(r.at)>=$(at9 4)000).map(r=>({at:Date.parse(r.at),title:r.title,body:r.body,tag:r.tag,mail:r.mail})))===JSON.stringify([$(sent $(at9 4) TermenServer "$(in7 11)" srv4444),$(sent $(at9 5) TermenLocal "$(in7 12)" loc5555)])"
json _reminders "$plan"
json _phones 'x.length===0'
alarm_at $(at9 4)

step "12e. Telefonul legat: serverul are tokenul, alarma locală dispare"
mark=$(curl -s $FAKE/_log | node -e 'console.log(JSON.parse(require("fs").readFileSync(0,"utf8")).length)')
curl -sf -X POST $FAKE/_fcm -d '{"on":true}' >/dev/null
fresh
json _phones 'JSON.stringify(x)===JSON.stringify([{token:"proba-token-fals-0123456789",platform:"android",lang:"ro"}])'
json _reminders "$plan"
lchk "(a=>{const i=a.findIndex(x=>x.p.endsWith('/set_reminders')&&x.s===200),k=a.findIndex(x=>x.p.endsWith('/register_fcm')&&x.s===204);return i>=0&&k>i})(l.slice($mark))" # întâi programul, apoi telefonul
# linked: singura alarmă rămasă e cea care reia legătura, la o zi după acum; niciun memento nu mai e pus aici
linked() { local a n; for i in $(seq 30); do a=$(armed); n=$(phone_now); if [[ "$a" =~ ^[0-9]+$ ]] && [ $a -gt $((n + 82800)) ] && [ $a -le $((n + 86400)) ]; then echo "Legat: alarma locală de la $(ts $1) nu mai e, rămâne reluarea de la $(ts $a)"; return 0; fi; sleep 1; done; echo "ALARMA LOCALĂ e tot aici: [$(ts "$a")]"; return 1; }
linked $(at9 4)
ui tap "Mai mult" --last
ui tap "Notificări" --has --scroll
ui find "Unde le primești" --scroll >/dev/null; adb shell input swipe 540 1700 540 900 300
ui find "Memento-urile vin de la server pe acest telefon, chiar și cu aplicația închisă." >/dev/null
shot notif-server
night notif-server-night "Memento-urile vin de la server"
closed; clock $(($(at9 4) + 600)); closed; linked $(at9 5)
notes_are "" # a trecut ora lui TermenServer: îl trimite serverul, de aici nu sună (cele de dinainte au dispărut la force-stop-ul din `put` și `fresh`)
json _reminders "$plan"

step "12f. Deconectat: tokenul pleacă de pe server, memento-urile sună din nou de aici"
mark=$(curl -s $FAKE/_log | node -e 'console.log(JSON.parse(require("fs").readFileSync(0,"utf8")).length)')
fresh
ui tap "Mai mult" --last
ui tap "Gestionează" --scroll
ui find "Contul tău" >/dev/null
ui tap "Deconectează-te" --scroll; sleep 1
ui tap "Apasă din nou ca să te deconectezi" --scroll
chk '!s.acct && f("TermenServer") && f("TermenLocal")'
json _phones 'x.length===0'
lchk "(a=>{const i=a.findIndex(x=>x.m==='DELETE'&&x.p==='/rest/v1/fcm_tokens'&&x.s===204),k=a.findIndex(x=>x.p==='/auth/v1/logout');return i>=0&&k>i})(l.slice($mark))"
alarm_at $(at9 5)
notes_are ""
rings $(at9 5) TermenLocal "$(in7 12)"
adb shell cmd statusbar expand-notifications
ui find TermenLocal >/dev/null
shot remind-shade-signed-out
adb shell cmd statusbar collapse

step "Sfârșitul: Firebase neatins, fără ANR sau crash"
if [ "$(firebase)" != "$firebase0" ]; then echo "proba a pornit biblioteca Firebase"; false; fi
# 8. Poarta, de la repornire încoace (înainte de ea a rulat la 12a)
trap - ERR
gate
