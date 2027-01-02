#!/bin/bash
# Rulează în emulator: proba de preluare peste aplicația Capacitor reală (import.json, import.png), apoi zi.png și noapte.png.
set -eE # E: diagnosticul de la eșec (trap ERR) vine și pentru o verificare picată într-o funcție
. .github/android-common.sh
STEP="1-11 (vezi rândurile de mai sus)"
refreshed_once='l.filter(x=>x.p==="/auth/v1/token").length===1 && l.filter(x=>x.p==="/auth/v1/token"&&x.s===200).length===1'

# 1. Aplicația Capacitor de test (debuggable, aceeași cheie), cu date semănate în localStorage
old_app
# DevTools a expirat o dată: până la 3 încercări
# „Buletin” e amânat până la old_at; ora memento-urilor e la două minute după, deci atunci vine și unul obișnuit
for t in 1 2 3; do old_at=$((($(phone_now) + 134) / 60 * 60)); node android/tools/seed-webview.mjs 9222 $FAKE $old_at "$(adb shell date -d @$((old_at + 120)) +%H:%M | tr -d '\r')" && break; [ $t = 3 ] && exit 1; sleep 5; done
sleep 3 # lasă WebView-ul să scrie pe disc înainte de oprire
closed # nu force-stop: Android nu mai anunță actualizarea unei aplicații oprite așa, iar Google Play nu oprește aplicația înainte
adb shell run-as ro.latimp.app cat shared_prefs/NOTIFICATION_STORE.xml > store.tmp # scris chiar de pluginul ei, la programare
grep -q "lt-sz-${old_at}000~bul9999~g" store.tmp
# memento-ul obișnuit de la ora aleasă, cu textul scris de aplicația veche: „titlu|text”
old2=$(node -e 'const l=[...require("fs").readFileSync("store.tmp","utf8").matchAll(/<string name="\d+">([\s\S]*?)<\/string>/g)].map(m=>JSON.parse(m[1].replace(/&quot;/g,"\"").replace(/&lt;/g,"<").replace(/&gt;/g,">").replace(/&amp;/g,"&"))).filter(n=>Date.parse(n.schedule.at)===+process.argv[1]);if(l.length!==1)throw new Error("la ora memento-urilor sunt "+l.length);console.log(l[0].title+"|"+l[0].body)' $((old_at + 120))000)
echo "Programate de aplicația veche: $(grep -c '<string' store.tmp)"
adb forward --remove tcp:9222
old_firebase
is_offline || { echo "rețeaua a revenit cât rula aplicația veche: $(adb shell dumpsys connectivity | grep 'Active default')"; exit 1; }

# 2. Aplicația Kotlin peste ea (actualizare), preia datele la prima pornire
adb install -r "$kotlin_apk"
online # aplicația veche e înlocuită; de aici doar APK-ul cu serverul fals
adb logcat -c; log_mark # poarta de la final (ANR/crash LaTimp) numără doar de aici, nu faza de semănare Capacitor
adb shell cmd locale set-app-locales ro.latimp.app --locales ro-RO # Agenda în română, ca referința
# 2a. Înainte de prima deschidere: memento-urile programate de aplicația veche vin la ora lor, cu textele ei; atingerea celui obișnuit deschide aplicația, care preia datele.
# El nu mai vine o dată, deși agenda îl cere și ora lui e din ultimele 24 de ore (cel amânat n-ar avea cum: amânarea a trecut).
awake; closed
rings_at $old_at Buletin "Ai cerut să-ți amintim acum."
closed; rings_at $((old_at + 120)) "${old2%%|*}" "${old2#*|}"
adb shell run-as ro.latimp.app ls files > files.tmp; if grep -qE 'buzunar|legacy|remind' files.tmp; then echo "ceva a fost preluat fără ecran"; cat files.tmp; exit 1; fi
adb shell run-as ro.latimp.app cat shared_prefs/NOTIFICATION_STORE.xml | cmp - store.tmp; rm store.tmp files.tmp # doar citit
closed # altfel atingerea ar putea găsi procesul receptorului încă pornit; așa pornește de la zero, cu preluarea încă de făcut
adb shell cmd statusbar expand-notifications
ui find "${old2%%|*}" >/dev/null
ui tap '^Expand' --re; sleep 2 # grupul strâns, făcut de Android din memento-uri și din cererea de deschidere: atingerea lui ar deschide doar aplicația
adb exec-out screencap -p > update-shade.png
# Pe text, nu pe titlu: într-un rând strâns din grup, atingerea titlului scurt nu ajunge la Android ca o apăsare pe notificare. Se repetă doar cât notificarea e încă acolo:
# odată apăsată, ea dispare, iar aplicația trebuie să deschidă termenul din prima.
for t in 1 2 3; do ui tap "${old2#*|}"; sleep 3; left=$(notes); if ! grep -qF "${old2%%|*}: " <<<"$left"; then break; fi; done
if grep -qF "${old2%%|*}: " <<<"$left"; then echo "notificarea nu s-a lăsat apăsată"; exit 1; fi
echo "Notificarea apăsată din încercarea $t"
ui find "Nume sau titlu" >/dev/null
[ "$(ui edit 1 --text)" = "${old2%%|*}" ]
hidekb; adb shell input keyevent 4 # înapoi la Agendă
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
notes_are "Buletin: Ai cerut să-ți amintim acum." # cel neatins; cel apăsat nu a mai venit, iar cererea de deschidere a dispărut
adb shell run-as ro.latimp.app cat shared_prefs/com.google.firebase.messaging.xml | grep -q 'name="auto_init" value="false"'

# 2b. 3a, preluarea contului: tokenul expirat se reîmprospătează o singură dată, baza veche se preia,
# schimbarea din cont rămâne, iar termenul șters din cont rămâne șters (server, disc, ecran)
# Prezent / absent în toată agenda, nu doar pe ecranul vizibil: prin căutarea aplicației.
# Tastatura emulatorului a pus o dată o literă în plus: se citește ce s-a scris și se ia de la capăt.
search() { local i got; for i in 1 2 3; do fresh; ui tap "Caută în aplicație"; ui edit 1; adb shell input text "${1// /%s}"; hidekb; got=$(ui edit 1 --text); if [ "$got" = "$1" ]; then return 0; fi; echo "Căutarea, încercarea $i: scris „$1”, citit „$got”"; done; echo "CĂUTAREA nu a primit textul „$1”"; return 1; }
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

# 3. Capturile de zi și noapte
adb shell cmd uimode night no
fresh # închide foaia de căutare rămasă de la 2b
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
adb shell settings put global hide_error_dialogs 1 # ANR-ul lansatorului („Quickstep isn't responding”) acoperea aplicația
# exact un abonament „Proba” de 9 lei în fișierul de pe disc
has_proba() { adb shell run-as ro.latimp.app cat files/buzunar.v2.json | node -e 'const i=JSON.parse(require("fs").readFileSync(0,"utf8")).items.filter(x=>x.n==="Proba");process.exit(i.length===1&&i[0].g==="sub"&&i[0].p===9?0:1)'; }
adb shell cmd uimode night no
adb shell am force-stop ro.latimp.app
adb shell am start -n ro.latimp.app/.MainActivity
ui tap "Adaugă un termen"
ui find "Abonament" >/dev/null; sleep 1
adb exec-out screencap -p > add-menu.png
ui tap "Abonament"
ui find "Nume" >/dev/null; sleep 1
adb exec-out screencap -p > add-sheet.png
ui edit Nume; adb shell input text Proba; hidekb
ui edit "Preț (lei)" --scroll; adb shell input text 9; hidekb
ui tap "Salvează" --scroll
for i in $(seq 10); do has_proba && break; sleep 1; done; has_proba # scris pe disc imediat
ui find "Proba" --has --scroll >/dev/null; sleep 1
adb exec-out screencap -p > after-save.png
adb shell am force-stop ro.latimp.app
adb shell am start -n ro.latimp.app/.MainActivity
ui find "Proba" --has --scroll >/dev/null # cardul vine de pe disc, după repornire
has_proba
# Editează din „⋯” de pe card
ui tapin "Proba" "Detalii" # un abonament n-are „Editează” pe card: „Detalii” deschide direct foaia de editare, ca pe site (`editItem`)
ui find "Nume" >/dev/null; sleep 1
adb exec-out screencap -p > edit-sheet.png
# Șterge de două ori, apoi „Anulează” în cele 5 s
ui tap "Șterge" --scroll; sleep 1
ui tap "Apasă din nou ca să ștergi" --scroll
(sleep 0.7; adb exec-out screencap -p > undo.png) & # în paralel cu căutarea lui „Anulează”, ca să nu întârzie atingerea
shot_pid=$!
ui tap "Anulează"
wait $shot_pid # nu `wait` simplu: ar aștepta și serverul fals, care nu se oprește
ui find "Proba" --has --scroll >/dev/null
sleep 7 # după fereastra de 5 s: o ștergere rămasă în urmă ar fi pe disc până acum
has_proba

# 6. 2b2: acțiunile cardului, fiecare verificată strict pe disc (buzunar.v2.json)
adb shell cmd uimode night no
adb shell am force-stop ro.latimp.app
adb shell am start -n ro.latimp.app/.MainActivity
ui find "Dentist" --has --scroll >/dev/null; sleep 1
adb exec-out screencap -p > card-actions.png
# 6a. Amână pe Dentist (singurul termen ne-abonament în 7 zile; abonamentele n-au „Amână” pe site): prima opțiune
ui more "Dentist"
ui tap "Amână"
ui find "Renunță" >/dev/null; sleep 1
adb exec-out screencap -p > snooze.png
snz_label=$(ui tap '^(Peste 3 ore|Cu o zi înainte de termen|[^,\n]+, \d\d:\d\d)$' --re --text)
echo "Opțiunea aleasă: $snz_label"
tz=$(adb shell getprop persist.sys.timezone | tr -d '\r'); dev_today=$(adb shell date +%Y-%m-%d | tr -d '\r')
# prima opțiune „Mâine, HH:MM” => exact mâine la HH:MM în fusul emulatorului; „Peste 3 ore” => oră fixă la 2-4 h de acum; altfel doar fereastra
snz_ok=$(TZ=$tz node -e 'const [lab,today]=process.argv.slice(1);const m=lab.match(/^Mâine, (\d\d):(\d\d)$/);globalThis.L=lab;if(m){const [y,mo,d]=today.split("-").map(Number);console.log("eq:"+new Date(y,mo-1,d+1,+m[1],+m[2]).toISOString())}else if(lab==="Peste 3 ore")console.log("hour");else console.log("window")' "$snz_label" "$dev_today")
echo "Așteptat: $snz_ok (fus $tz, azi pe emulator $dev_today)"
chk 'f("Dentist").snc===1 && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\.\d{3}Z$/.test(f("Dentist").snz) && Date.parse(f("Dentist").snz)>Date.now()+20*60000 && Date.parse(f("Dentist").snz)<Date.now()+48*3600000 && ("'"$snz_ok"'".startsWith("eq:") ? f("Dentist").snz==="'"${snz_ok#eq:}"'" : "'"$snz_ok"'"==="hour" ? Date.parse(f("Dentist").snz)%3600000===0 && Date.parse(f("Dentist").snz)<Date.now()+4*3600000 : true)'
disk | node -e 'const d=JSON.parse(require("fs").readFileSync(0,"utf8")).items.find(x=>x.n==="Dentist");console.log("Dentist după Amână:",JSON.stringify(d))'
# 6b. Gata pe Dentist: termenul dispare, restul rămâne
ui tapin "Dentist" "Gata" --last
chk '!f("Dentist") && f("Netflix") && f("Proba")'
# 6c. ITP Dacia: „Am reînnoit” (pe card e „Rezolvă”, „Am reînnoit” e în „⋯”): data avansează cu rep luni
itp0=$(disk | node -e 'const i=JSON.parse(require("fs").readFileSync(0,"utf8")).items.find(x=>x.t==="itp");console.log(i.d,i.rep)')
echo "ITP înainte: $itp0"
itp_exp=$(node -e 'const [d0,rep]=process.argv[1].split(" ");const [y,m,d]=d0.split("-").map(Number);const t=new Date(Date.UTC(y,m-1+Number(rep),1));t.setUTCDate(Math.min(d,new Date(Date.UTC(t.getUTCFullYear(),t.getUTCMonth()+1,0)).getUTCDate()));console.log(t.toISOString().slice(0,10))' "$itp0")
ui more "ITP · Dacia" --last
ui tap "Am reînnoit"
chk "s.items.find(x=>x.t==='itp').d==='$itp_exp' && s.items.find(x=>x.t==='itp').hist.length===1 && s.items.find(x=>x.t==='itp').hist[0].d==='${itp0% *}'"
echo "ITP după: $itp_exp"
# 6d. Foaia de editare a ITP-ului (captura itp.png), fără salvare
ui more "ITP · Dacia" --last
ui tap "Editează"
ui find "Calculează data ITP" --scroll >/dev/null; sleep 1
adb exec-out screencap -p > itp.png
adb shell am force-stop ro.latimp.app
adb shell am start -n ro.latimp.app/.MainActivity
# 6e. Netflix: Detalii = foaia de editare (details.png), moneda EUR, preț 12: cu, pa și p (EUR = 5 din app_config al serverului fals)
ui tapin "Netflix" "Detalii" --last
ui find "Nume" >/dev/null; sleep 1
adb exec-out screencap -p > details.png
ui edit 2 --scroll; adb shell input keyevent 123; for i in 1 2 3 4 5 6; do adb shell input keyevent 67; done; adb shell input text 12; hidekb
ui tap '^lei(\W.*)?$' --re --scroll
ui tap "EUR"
sleep 1
adb exec-out screencap -p > currency.png
ui tap "Salvează" --scroll
chk 'f("Netflix").cu==="EUR" && f("Netflix").pa===12 && f("Netflix").p===60 && f("Netflix").ph.length===1 && f("Netflix").ph[0].p===40'
disk | node -e 'const d=JSON.parse(require("fs").readFileSync(0,"utf8")).items.find(x=>x.n==="Netflix");console.log("Netflix după EUR:",JSON.stringify(d))'

# 7. 2c: meniul Agendei, căutarea, calendarul, insula și estomparea
adb shell cmd uimode night no
adb shell am force-stop ro.latimp.app
adb shell am start -n ro.latimp.app/.MainActivity
# 7a. Atingerea filei Agendă active deschide meniul; „Abonamente” strânge meniul și pune filtrul
ui tap "Agendă" --last # titlul ecranului are același text: fila e nodul de jos
ui find "Ce vezi" >/dev/null; sleep 1
adb exec-out screencap -p > menu.png
ui tap '^Abonamente' --re
ui find "Filtre · Abonamente" --has >/dev/null
ui find "Plătești acum" --has >/dev/null
sleep 1
# 7b. Căutarea: „netf” găsește Netflix; atingerea lui readuce filtrul pe „Toate” și duce la card
ui tap "Caută în aplicație"
ui edit 1; adb shell input text netf; hidekb
ui find "Netflix" --has >/dev/null; sleep 1
adb exec-out screencap -p > search.png
ui tap "Netflix" # exact: în foaie rezultatul e un nod cu titlul singur; cardul din spate nu e în dump
ui find "Filtre" >/dev/null # exact: cu filtrul „Abonamente” ar fi „Filtre · Abonamente”
ui card Netflix 'lei/lună' --scroll >/dev/null # cardul însuși (titlul și prețul lui); „Ce urmează” și eroul nu au prețul
# 7c. Calendarul: ziua unui termen din luna curentă arată cardul; „Adaugă în ziua asta” scrie termenul pe data zilei
dev_today=$(adb shell date +%Y-%m-%d | tr -d '\r')
# primul abonament lunar al lunii (Netflix sau Spotify): cardul lui are preț, deci se deosebește de cartonașul din „Ce urmează”
read -r cal_day cal_name < <(disk | node -e 'const m=process.argv[1].slice(0,7);const i=JSON.parse(require("fs").readFileSync(0,"utf8")).items.find(x=>x.d&&x.d.startsWith(m)&&x.g==="sub"&&x.c==="m");if(!i)process.exit(1);console.log(i.d,i.n)' "$dev_today")
echo "Ziua aleasă: $cal_day ($cal_name)"
ui tap "Calendar"
ui find "Luna următoare" >/dev/null
ui tap "^$((10#${cal_day:8:2})) [^,]*, \d+ termen" --re
ui find "Adaugă în ziua asta" >/dev/null; sleep 1
ui absent "Nimic în ziua asta."
adb exec-out screencap -p > calendar.png
night night-calendar "Adaugă în ziua asta"
ui tap "Adaugă în ziua asta"
ui find "Nume" >/dev/null; sleep 1
ui edit Nume; adb shell input text ZiProba; hidekb
ui edit "Preț (lei)" --scroll; adb shell input text 5; hidekb
ui tap "Salvează" --scroll
chk "f('ZiProba') && f('ZiProba').d==='$cal_day'"
disk | node -e 'const d=JSON.parse(require("fs").readFileSync(0,"utf8")).items.find(x=>x.n==="ZiProba");console.log("ZiProba:",JSON.stringify(d))'
ui card ZiProba 'lei/(lună|an)' --scroll >/dev/null # cardul termenului nou în ziua aleasă
ui card "$cal_name" 'lei/lună' --scroll >/dev/null # și cardul de dinainte al zilei (sub butoanele zilei, deci se derulează la el; nu doar lipsa mesajului gol)
ui absent "Nimic în ziua asta." # ziua aleasă are carduri (cel de mai jos e „⋯” de pe cardurile ei, nu din „Ce urmează”)
ui find "Mai multe acțiuni" --scroll >/dev/null
# 7d. Insula: „Vaccin” (azi - 3 zile, fără rostogolire) e singurul termen expirat din datele semănate, deci pastila arată „!” roșu (iCloud, azi - 2 zile, se rostogolește singur)
adb shell am force-stop ro.latimp.app
adb shell am start -n ro.latimp.app/.MainActivity
ui find "A expirat ceva. Atinge pentru detalii" >/dev/null; sleep 1
adb exec-out screencap -p > island.png
ui tap "A expirat ceva. Atinge pentru detalii"
ui find "Deschide" >/dev/null; sleep 1
adb exec-out screencap -p > island-open.png
ui tap "Deschide"
ui card Vaccin 'Programare' --scroll >/dev/null # cardul (are eticheta grupului); eroul nu mai există cât insula poartă alerta, iar rândul insulei nu are etichetă
# 7e. Meniul „+” cu fundalul estompat
ui tap "Adaugă un termen"
ui find "Abonament" >/dev/null; sleep 1
adb exec-out screencap -p > blur.png
adb shell input keyevent 4

# 9. 2d: banii. Meniul Agendei -> Abonamente, cardurile Control, foaia de prognoză, blocul Banii mei și ecranul cu bule
fmt() { node -e 'console.log(String(process.argv[1]).replace(/\B(?=(\d{3})+(?!\d))/g,"."))' "$1"; } # `money()` din aplicație: separator de mii „.”, fără zecimale
# totalul așteptat „Pe lună, în total”: abonamentele pe lună (anualele /12) plus facturile cu sumă, citite strict din fișierul de pe disc
tot=$(disk | node -e 'let t=0;for(const x of JSON.parse(require("fs").readFileSync(0,"utf8")).items){if(x.ex)continue;const p=Number(x.p);if(!(p>0))continue;if(x.g==="sub")t+=x.c==="y"?p/12:p;else if(x.g==="fac")t+=p}console.log(Math.round(t))')
echo "Total lunar așteptat: $tot"
[ "$tot" -gt 0 ]
adb shell cmd uimode night no
adb shell am force-stop ro.latimp.app
adb shell am start -n ro.latimp.app/.MainActivity
# meniul Agendei pe noapte: la schimbarea temei se închide singur, deci se deschide după
adb shell cmd uimode night yes; sleep 4
ui tap "Agendă" --last
ui find "Ce vezi" >/dev/null; sleep 1
adb exec-out screencap -p > night-menu.png
adb shell input keyevent 4
adb shell cmd uimode night no; sleep 3
ui tap "Agendă" --last
ui find "Ce vezi" >/dev/null; sleep 1
ui tap '^Abonamente' --re
ui find "Filtre · Abonamente" --has >/dev/null
# 9a. „Pe lună, în total”: totalul din datele de pe disc și „Cam … pe an”
ui find "Pe lună, în total" --scroll >/dev/null
adb shell input swipe 540 1700 540 1300 300; sleep 1; adb shell input swipe 540 1700 540 1400 300; sleep 1 # cardul urcă, ca în referință
adb exec-out screencap -p > money.png
night night-money "Pe lună, în total"
ui card "Total" "^$(fmt "$tot") lei" >/dev/null
ui find "Cam $(fmt $((tot * 12))) lei pe an" --has >/dev/null
# 9b. „Bugetul lunii”: venitul 3000 și ieșirile 400; scrierea vine la „Gata” sau la pierderea focusului (se încearcă ambele), apoi se verifică pe disc
ui find "Bugetul lunii" --scroll >/dev/null
adb shell input swipe 540 1700 540 1300 300; sleep 1
ui edit 1; adb shell input text 3000; adb shell input keyevent 66; sleep 1 # 66 = Enter = acțiunea „Gata” a tastaturii
hidekb
ui edit 2; adb shell input text 400; adb shell input keyevent 66; sleep 1 # mutarea focusului pe câmpul 2 scrie venitul și dacă „Gata” n-a prins
hidekb
ui edit 1 >/dev/null # pierderea focusului scrie ieșirile și dacă „Gata” n-a prins
hidekb
chk 's.bud && s.bud.inc===3000 && s.bud.fun===400'
disk | node -e 'console.log("bud:",JSON.stringify(JSON.parse(require("fs").readFileSync(0,"utf8")).bud))'
ui find "Rămân după abonamente și facturi" --has --scroll >/dev/null
ui card "Rămân după abonamente și facturi" "^$(fmt $((3000 - tot))) lei" >/dev/null
ui find "cam 100 lei" --has --scroll >/dev/null # ieșirile pe weekend: 400 / 4
adb exec-out screencap -p > budget.png
# 9c. „Următoarele 12 luni”: foaia se deschide, apoi se închide
ui tap "Următoarele 12 luni" --scroll
ui find "Plățile cunoscute" --has >/dev/null
ui find "Pune deoparte cam" --has >/dev/null
sleep 1
adb exec-out screencap -p > forecast.png
ui tap "Închide" --scroll
sleep 1
ui absent "Plățile cunoscute" --has
# 9d. Fila Mai mult: blocul „Banii mei” (desc: „Banii mei: N lei pe lună”), apoi ecranul cu bule
ui tap "Mai mult" --last
ui find '^Banii mei: \d[\d.]* lei pe lună' --re >/dev/null; sleep 1
adb exec-out screencap -p > more.png
night night-more "Banii mei"
ui tap '^Banii mei: \d[\d.]* lei pe lună' --re
ui find "Cât te costă pe lună, pe categorii" >/dev/null; sleep 3 # bulele se așază (numărătoarea și arcurile; animațiile sistemului sunt oprite)
adb exec-out screencap -p > banii.png
night night-banii "Cât te costă pe lună, pe categorii"
# Netflix e în „Streaming”: bula categoriei o deschide
ui tap '^Streaming, \d[\d.]* lei pe lună' --re
ui find "‹ Toate" >/dev/null; sleep 3
adb exec-out screencap -p > banii-cat.png
nflx=$(disk | node -e 'console.log(JSON.parse(require("fs").readFileSync(0,"utf8")).items.find(x=>x.n==="Netflix").p)')
ui find "^Netflix[\s\S]*\b$(fmt "$nflx") lei" --re >/dev/null # rândul plății (un singur nod: nume, dată, sumă)
# Înapoi: întâi iese din categorie (toate categoriile), apoi din Banii mei (blocul)
adb shell input keyevent 4
ui find "Cât plătești pe lună, pe categorii" >/dev/null # `abText` (q8j) îl pune înapoi după ce închizi categoria
ui absent "‹ Toate"
adb shell input keyevent 4
ui find '^Banii mei: \d[\d.]* lei pe lună' --re >/dev/null
# 9e. „+” sub meniul Agendei deschis: Agenda, apoi a doua atingere a filei deschide meniul
adb shell am force-stop ro.latimp.app # pornire nouă: „+” e la vedere (după derulare se ascunde)
adb shell am start -n ro.latimp.app/.MainActivity
fab=$(ui find "Adaugă un termen") # centrul lui „+” cât meniul e închis
ui tap "Agendă" --last
ui find "Ce vezi" >/dev/null; sleep 1
adb exec-out screencap -p > menu-plus.png
# „+” e acoperit de meniu: atingerea locului lui cade în meniu/voal și nu deschide meniul de adăugare
adb shell input tap $fab; sleep 1
ui absent "Abonament" # opțiunile meniului „+” (exact: „Abonamente” din filtre e alt text)
adb exec-out screencap -p > menu-plus-tap.png
adb shell input keyevent 4

# 10. 3a: contul și sincronizarea cu serverul fals
add() { # add <nume>: abonament de 3 lei din „+”
  # întâi meniul deschis: pe agenda goală „Abonament” e și un început din ecranul de sub el
  ui tap "Adaugă un termen"; ui find "Eveniment de viață" >/dev/null; ui tap "Abonament" --last; ui find "Nume" >/dev/null; sleep 1
  ui edit Nume; adb shell input text $1; hidekb
  ui edit "Preț (lei)" --scroll; adb shell input text 3; hidekb
  ui tap "Salvează" --scroll
  chk "f('$1')"
}
onscreen() { fresh; ui find "$1" --has --scroll >/dev/null; }
# 10a. Trimitere: termenul nou ajunge în rândul din cont, fără `fam`
adb shell cmd uimode night no
fresh
add Trimis
rchk 'f("Trimis") && !("fam" in s)'
chk 's.fam.code==="PROBA-COD-FAMILIE"'
# 10b. Aducere și unire: un termen „din alt telefon”, apoi revenirea în prim-plan
adb shell input keyevent 3; sleep 1
curl -sf -X POST $FAKE/_edit -d "{\"add\":[{\"id\":\"t1\",\"g\":\"per\",\"t\":\"prog\",\"n\":\"DinTelefon\",\"d\":\"$(date -d '+2 days' +%F)\"}]}" >/dev/null
adb shell am start -n ro.latimp.app/.MainActivity
chk 'f("DinTelefon") && f("Trimis")'
rchk 'f("DinTelefon") && f("Trimis") && !("fam" in s)'
onscreen DinTelefon
onscreen Trimis
# 10c. Server căzut (503): termenul adăugat rămâne doar pe telefon; între timp contul se schimbă (redenumit, șters, adăugat în altă parte).
# După revenire unirea le păstrează pe toate, inclusiv pe cel netrimis.
edit() { curl -sf -X POST $FAKE/_edit -d "$1" >/dev/null; }
item() { echo "{\"id\":\"$1\",\"g\":\"per\",\"t\":\"prog\",\"n\":\"$2\",\"d\":\"$(date -d "+$3 days" +%F)\"}"; }
curl -sf -X POST $FAKE/_down -d '{"down":true}' >/dev/null
fresh
add Cadere
lchk 'l.some(x=>x.p==="/rest/v1/user_state"&&x.s===503)'
rchk '!f("Cadere")'
edit "{\"rename\":{\"Buletin nou\":\"Buletin mutat\"},\"remove\":[\"Trimis\"],\"add\":[$(item t2 Altundeva 3)]}"
ui tap "Mai mult" --last
ui find "Nu am putut salva copia" --has --scroll >/dev/null
curl -sf -X POST $FAKE/_down -d '{"down":false}' >/dev/null
adb shell input keyevent 3; sleep 1
adb shell am start -n ro.latimp.app/.MainActivity
merged='f("Cadere") && f("Altundeva") && f("Buletin mutat") && !f("Buletin nou") && !f("Trimis") && f("DinTelefon")'
rchk "$merged && !(\"fam\" in s)"
chk "$merged"
found Cadere
found Altundeva
found "Buletin mutat"
missing Trimis
missing "Buletin nou"
# 10c2. Versiune veche la trimitere: contul se schimbă cât aplicația e deschisă, PATCH-ul primește [], apoi citește, unește și retrimite
fresh
ui find "Adaugă un termen" >/dev/null; sleep 3 # sincronizarea de la pornire e gata
edit "{\"add\":[$(item t3 Intretimp 4)]}"
mark=$(curl -s $FAKE/_log | node -e 'console.log(JSON.parse(require("fs").readFileSync(0,"utf8")).length)')
add Vechi
rchk 'f("Vechi") && f("Intretimp") && !("fam" in s)'
chk 'f("Vechi") && f("Intretimp")'
lchk "(a=>{const i=a.findIndex(x=>x.m==='PATCH'&&x.empty);const b=a.slice(i+1);return i>=0&&b.some(x=>x.m==='GET'&&x.p==='/rest/v1/user_state'&&x.s===200)&&b.some(x=>x.m==='PATCH'&&x.s===200&&!x.empty)})(l.slice($mark))"
# 10d. Fără rețea de tot (wifi și date oprite), apoi revenire fără să atingem aplicația: o trezește NetworkCallback
fresh
ui find "Adaugă un termen" >/dev/null; sleep 3 # sincronizarea de la pornire se termină cu rețea
offline
add Avion
t0=$(date +%s) # prima încercare eșuată e chiar acum; reîncercarea cu pauză ar veni la 60 s după ea
sleep 4
rchk '!f("Avion")'
online
rchk 'f("Avion")'
took=$(($(date +%s) - t0))
echo "Fără rețea -> în cont după $took s (reîncercarea cu pauză vine la 60 s)"
[ $took -lt 55 ]
# 10e. Blocul cu cont, foaia contului, deconectare
fresh
ui tap "Mai mult" --last
ui find "Gestionează" --scroll >/dev/null
ui find "Copie salvată în cont" --has --scroll >/dev/null
adb shell input swipe 540 1700 540 1100 300; sleep 1
shot account-block
ui tap "Gestionează" --last --scroll # al contului; cel de mai sus e al Familiei
ui find "Contul tău" >/dev/null
shot account-me
ui tap "Deconectează-te" --scroll; sleep 1
ui tap "Apasă din nou ca să te deconectezi" --scroll
chk '!s.acct && f("Avion")'
lchk 'l.some(x=>x.p==="/auth/v1/logout")'
ui find "Creează un cont sau conectează-te" --has --scroll >/dev/null
shot account-block-out
# cât e deconectat, agenda se schimbă în ambele părți
fresh
add DoarAici
curl -sf -X POST $FAKE/_edit -d "{\"add\":[{\"id\":\"t4\",\"g\":\"per\",\"t\":\"prog\",\"n\":\"DoarInCont\",\"d\":\"$(date -d '+1 days' +%F)\"}]}" >/dev/null
writes='l.filter(x=>x.p==="/rest/v1/user_state"&&x.m!=="GET").length'
before=$(curl -s $FAKE/_log | node -e 'const l=JSON.parse(require("fs").readFileSync(0,"utf8"));console.log(eval(process.argv[1]))' "$writes")
# 10f. Conectare cu codul
ui tap "Mai mult" --last
ui tap "Creează un cont sau conectează-te" --has --scroll
ui find "Cont LaTimp" >/dev/null
shot account-start
ui edit 1; adb shell input text ana@test.ro; hidekb
ui tap "Am cel puțin 16 ani" --has --scroll
ui tap "Trimite e-mailul" --scroll
ui find "Verifică e-mailul" >/dev/null; sleep 1; hidekb
shot account-code
# plecat la e-mail și revenit din lansator (singleTask): același ecran, cu foaia deschisă
adb shell input keyevent 3; sleep 2
adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n ro.latimp.app/.MainActivity
ui find "Verifică e-mailul" >/dev/null
ui edit 1; adb shell input text 12345678; hidekb
ui tap "Conectează-te" --scroll
ui find "Ai deja o agendă în cont" >/dev/null
shot account-choose
# 10g. Proces oprit între cod și alegere: foaia reluată ajunge tot la alegere, fără să fi trimis nimic
adb shell am force-stop ro.latimp.app
adb shell "run-as ro.latimp.app sed -i 's/name=\"ln\" value=\"true\"/name=\"ln\" value=\"false\"/' shared_prefs/remind.xml"; ln false # ca un telefon nou, pe care nu le-a pornit nimeni
lchk "$writes===$before"
adb shell am start -n ro.latimp.app/.MainActivity
ui tap "Mai mult" --last
ui tap "Creează un cont sau conectează-te" --has --scroll
ui find "Ai deja o agendă în cont" >/dev/null; sleep 3
lchk "$writes===$before"
chk '!s.acct && f("DoarAici") && !f("DoarInCont")'
rchk '!f("DoarAici")'
ui tap "Folosește agenda din cont" --scroll
chk 's.acct.e==="ana@test.ro" && f("DoarInCont") && !f("DoarAici")'
# contul vrea memento-uri, telefonul le are oprite: întrebarea vine o dată
ui find "În contul tău memento-urile sunt pornite, dar pe acest telefon sunt oprite." >/dev/null
shot prime-account
ui tap "Da, trimite-mi notificări"
ln true
rchk 'f("DoarInCont") && !f("DoarAici") && !("fam" in s)'
found DoarInCont
missing DoarAici
# 10h. Foaia contului pe temă întunecată
adb shell cmd uimode night yes
fresh
ui tap "Mai mult" --last
ui tap "Gestionează" --last --scroll
ui find "Contul tău" >/dev/null
shot account-dark
adb shell cmd uimode night no
# în tot drumul: o singură reîmprospătare și niciun `fam` în vreo cerere
lchk "$refreshed_once"
lchk 'l.every(x=>!x.fam)'

# 11. 3b: Notificări. Proba întreagă a memento-urilor (alarma, notificarea) e separată; aici ecranul, bannerul, prima întrebare și cererea de permisiune.
fresh
ui tap "Mai mult" --last
ui find "Notificări" --has --scroll >/dev/null
shot notif-row
ui tap "Notificări" --has --scroll
ui find "Când și cât de des îți amintim de termene" >/dev/null
shot notif-top
night notif-top-night "Primul memento"
ui tap "Repetă memento-ul" --has --scroll
chk 's.nt.rep===true'
adb shell input swipe 540 1700 540 1000 300
shot notif-repeat
ui find "Acte importante" --scroll >/dev/null; adb shell input swipe 540 1700 540 900 300
shot notif-look
ui find "Unde le primești" --scroll >/dev/null; adb shell input swipe 540 1700 540 900 300
ui find "Memento-urile sunt programate pe acest telefon și sună chiar și fără internet." >/dev/null
shot notif-where
ui find "Memento de test peste o oră" --scroll >/dev/null; for i in 1 2 3; do adb shell input swipe 540 1700 540 700 300; done
shot notif-bottom
night notif-bottom-night "Verifică"
ui tap "o săptămână"
chk 's.np>new Date().toISOString().slice(0,10)'
ui find "Memento-urile sunt în pauză" >/dev/null
shot notif-paused
ui tap "Pornește-le acum"
chk 's.np===""'
ui tap "Programează" --scroll
chk 'Date.parse(s.nt.test)>Date.now()+50*60000'
sleep 4; shot notif-test # mesajul din insulă a trecut
ui tap "Anulează"
chk '!("test" in s.nt)'
adb shell input swipe 540 900 540 1500 300
ui tap "Oprește"
ln false
chk 's.nt.push===true'
ui find "Pornește întâi notificările sau e-mailul, mai sus." --scroll >/dev/null
shot notif-off
adb shell input keyevent 4
ui find "e-mail · ana@test.ro" --has --scroll >/dev/null # Înapoi: Mai mult
# 11b. Bannerul: memento-ul de azi, ora 00:00, neverificat de ieri; apoi panoul insulei și linia din formular, cu notificările oprite
put "s.acct=null;s.onb=true;s.nh=[];s.np='';s.nl=Date.now()-864e5;Object.assign(s.nt,{d:7,h:'00:00',rep:false,ask:''});s.items=[{id:'ban1111',g:'per',t:'prog',n:'Dentist',d:'$(date -d '+7 days' +%F)'}]"
adb shell am start -n ro.latimp.app/.MainActivity
ui find "LaTimp · acum" --has >/dev/null; adb exec-out screencap -p > banner.png
chk 's.nh.length===1 && s.nh[0].t==="Dentist"'
sleep 7
ui tap "De rezolvat curând. Atinge pentru detalii"
ui find "Schimbă" >/dev/null
shot island-reminder
fresh
ui more "Dentist" --last
ui tap "Editează"
ui find "doar când deschizi aplicația" --has --scroll >/dev/null
shot form-reminder
# 11c. Prima întrebare și cererea de permisiune, din atingere
adb shell pm revoke ro.latimp.app android.permission.POST_NOTIFICATIONS
put "s.items=[]"
adb shell am start -n ro.latimp.app/.MainActivity
add Prima
ui find "Vrei să-ți amintim la timp?" >/dev/null
shot prime
night prime-night "Vrei să-ți amintim la timp?"
chk 's.nt.ask!==""'
ui tap "Da, trimite-mi notificări"
ui find '^A(llow|LLOW)$' --re >/dev/null # emulatorul îl scrie cu majuscule
shot permission
ui tap '^A(llow|LLOW)$' --re
ln true
chk 's.nt.push===true'

# 12. 3b: memento-urile adevărate, cu aplicația închisă. Nimic nu cheamă aplicația direct: sună alarma lui Android, Android repornește, un deget atinge notificarea.
# Ora: automată oprită; proba o mută aproape de memento, iar ultimul minut trece singur. Mutarea trezește și ea aplicația (ACTION_TIME_CHANGED), de aceea se verifică înainte de oră că notificarea încă nu e.

step "12. Pregătirea: trei termene, notificările pornite, ora automată oprită"
adb shell settings put global auto_time 0; adb shell settings put global auto_time_zone 0
[ "$(adb shell settings get global auto_time | tr -d '\r')" = 0 ]
tz=$(adb shell getprop persist.sys.timezone | tr -d '\r'); day0=$(adb shell date +%F | tr -d '\r')
day() { date -ud "$day0 +$1 days" +%F; }
at9() { TZ=$tz date -d "$(day $1) 09:00" +%s; } # memento-ul zilei 0+n
in7() { local d; d=$(day $1); echo "Termenul e în 7 zile, pe $((10#${d:8:2})) ${months[10#${d:5:2} - 1]}."; }
due() { echo "{id:'$1',g:'per',t:'prog',n:'$2',d:'$(day $3)'}"; } # cu 7 zile înainte sună în ziua n-7
awake
put "s.acct=null;s.np='';s.nh=[];s.nl=Date.now();Object.assign(s.nt,{d:7,h:'09:00',rep:false,day:false,wk:false,mr:false,push:true});s.items=[$(due sun1111 TermenSunat 8),$(due ste2222 TermenSters 9),$(due urm3333 TermenUrmator 10)]"
adb shell am start -n ro.latimp.app/.MainActivity
alarm_at $(at9 1)

step "12a. Repornirea telefonului: alarma e la loc, fără să deschidă cineva aplicația"
closed; alarm_at $(at9 1)
gate # repornirea golește logcat-ul
boot=$(adb shell cat /proc/sys/kernel/random/boot_id | tr -d '\r')
adb reboot
up=; for i in $(seq 120); do
  up=$(timeout 15 adb shell 'cat /proc/sys/kernel/random/boot_id; getprop sys.boot_completed; am get-started-user-state 0' 2>/dev/null | tr -d '\r' | paste -sd' ' || true)
  if [[ "$up" == *" 1 RUNNING_UNLOCKED"* && "$up" != "$boot"* ]]; then break; fi; up=; sleep 2
done
if [ -z "$up" ]; then echo "telefonul nu a repornit până la deblocarea memoriei"; false; fi
echo "Repornit: $up, ora $(ts "$(phone_now)")"
awake; log_mark
alarm_at $(at9 1) 90
woken
echo "Alarma după repornire: $(ts "$(armed)")"

step "12b. Alarma sună cu aplicația închisă, iar atingerea notificării deschide termenul"
rings $(at9 1) TermenSunat "$(in7 8)"
closed # atingerea pornește aplicația de la zero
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
ui more TermenSters --last
ui tap "Editează"
ui tap "Șterge" --scroll; sleep 1
ui tap "Apasă din nou ca să ștergi" --scroll
sleep 6 # trece „Anulează”
chk '!f("TermenSters") && f("TermenSunat") && f("TermenUrmator")'
alarm_at $(at9 3)
closed; clock $(($(at9 2) + 600)); closed; alarm_at $(at9 3)
notes_are ""
echo "Tăcere după ora termenului șters: $(ts "$(phone_now)")"
rings $(at9 3) TermenUrmator "$(in7 10)"

step "12d. Cu cont: programul ajunge la server, dar telefonul sună singur cât serverul nu trimite"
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
linked() { local a n; for i in $(seq 30); do a=$(armed); n=$(phone_now); if [[ "$a" =~ ^[0-9]+$ ]] && [ $a -gt $((n + 82800)) ] && [ $a -le $((n + 86400)) ] && [ "$a" != "$1" ]; then echo "Legat: alarma locală de la $(ts $1) nu mai e, rămâne reluarea de la $(ts $a)"; return 0; fi; sleep 1; done; echo "ALARMA LOCALĂ e tot aici: [$(ts "$a")]"; return 1; }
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
ui tap "Gestionează" --last --scroll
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
