#!/bin/bash
# Proba 4b pe emulator: ecranul gol, tutorialul primului termen, profilul, „Eveniment de viață”, pașii și istoricul, „Săptămâna ta”, „Anul tău”; la sfârșit, actualizarea peste aplicația veche cu exemplele ei.
# Pornește de la o instalare curată. Pașii sunt independenți: fiecare își scrie agenda (`seed`), iar unul picat își lasă diagnosticul (fail-<pas>*).
# Capturile se compară cu ochiul cu android/docs/ref/4b/.
set -eE
. .github/android-common.sh
SECRET='Logan|RCA|Pasul|valabil|primul tău termen|^Agend'
# seed '<expresie JS care schimbă s>': aplicația oprită, fără PIN, cu agenda asta; `s.nt.ask` e pus, deci întrebarea despre notificări nu vine decât dacă pasul îl golește
seed() { stop_app; adb shell run-as $W rm -f files/lock.json files/lock-tries.json; echo '{"onb":true,"items":[],"cars":[],"nt":{"d":7,"h":"09:00","ask":"x"},"at":5}' | write_state "$1"; start; }
# nothing_saved: niciun termen și nicio mașină pe disc (fișierul poate să nu existe încă)
nothing_saved() {
  local s; adb shell run-as $W pwd | grep -q $W; s=$(adb shell "run-as $W sh -c 'if [ -f files/buzunar.v2.json ]; then cat files/buzunar.v2.json; else echo {}; fi'")
  node -e 'const s=JSON.parse(process.argv[1]),n=(s.items??[]).length+(s.cars??[]).length;if(n){console.log("s-a scris ceva: "+JSON.stringify([s.items,s.cars]));process.exit(1)}' "$s"
}
look() { shot $1; night $1-night "$2"; } # zi și noapte
up() { adb shell input swipe 540 1700 540 ${1:-900} 600; sleep 1; }
value() { ui find '^Data( nunții| plecării)? [0-9-]*$' --re --text | grep -oE '[0-9-]+$' || true; } # ce scrie în câmpul datei
# pick <aaaa-ll-zz>: data aleasă cu degetul, din calendarul deschis de câmpul „Data”
long=(ianuarie februarie martie aprilie mai iunie iulie august septembrie octombrie noiembrie decembrie)
pick() {
  local from n i; from=$(value); [[ $from =~ ^20 ]] || from=$(date +%F)
  ui tap '^Data( nunții| plecării)? [0-9-]*$' --re; ui find OK >/dev/null
  n=$(((10#${1:0:4} * 12 + 10#${1:5:2}) - (10#${from:0:4} * 12 + 10#${from:5:2})))
  for ((i = 0; i < n; i++)); do ui tap 'luna (următoare|viitoare)|[Nn]ext month' --re; sleep 1; done
  ui tap "(^|[^0-9])$((10#${1:8:2})) ${long[10#${1:5:2} - 1]} ${1:0:4}" --re; ui tap OK
  sleep 1; if [ "$(value)" != "$1" ]; then echo "data aleasă e $(value), nu $1"; return 1; fi
}
# above <y> <text>…: fiecare stă întreg deasupra lui <y>; over_kb: deasupra tastaturii deschise. Mesajele scurte cer marginea tastaturii dinainte
above() { local t b; for t in "${@:2}"; do b=$(ui find "$t" --box); echo "tastatura începe la $1; „$t”: $b"; [ "${b##* }" -le "$1" ]; done; }
over_kb() { kb; sleep 1; above "$(kb_top)" "$@"; }
# save_kb <y>: „Salvează” cu tastatura deschisă: foaia se derulează deasupra ei
save_kb() { local i b; for i in $(seq 12); do b=$(ui find "Salvează" --box --once 2>/dev/null || true); if [ -n "$b" ] && [ "${b##* }" -lt "$1" ]; then ui tap "Salvează"; return 0; fi; adb shell input swipe 540 $(($1 - 150)) 540 $(($1 - 850)) 400; sleep 1; done; echo "„Salvează” nu ajunge deasupra tastaturii"; return 1; }
# tagged <titlu> <etichetă>: pe card, oricât de jos ar cădea rândul etichetei
tagged() { ui tapin "$1" "$2" --last --dry >/dev/null; }
centred() { local b y; b=$(ui card "$1" "$2" --box); read -r _ y _ _ <<<"$b"; echo "cardul „$1”: $b"; [ $y -gt 600 ] && [ $y -lt 1700 ]; } # fără derulare: l-a adus aplicația
next() { ui tap "Continuă" --scroll; }
later() { ui find "Vrei să-ți amintim la timp?" >/dev/null; chk 's.nt.ask!==""'; if [ -n "${1:-}" ]; then shot $1; fi; ui tap "Mai târziu"; gone "Vrei să-ți amintim la timp?"; }
nav() { adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.$1; sleep 4; [ "$(adb shell settings get secure navigation_mode | tr -d '\r')" = $2 ]; }

# agenda din capturile de referință 198–211; „g7” e la fix 7 zile, deci în afara săptămânii (azi și încă șase zile)
WEEK='s.nt.wk=true;s.prof={hide:true};s.cars=[{id:"k1",n:"Logan"}];s.items=[{id:"z1",g:"per",t:"zi",n:"Ana",d:d(2),rep:12,auto:true},{id:"i1",g:"auto",t:"itp",n:"Logan",car:"k1",d:d(2),rep:24,ss:[{t:"Programare la stație",dn:true},{t:"Talonul și cartea mașinii",dn:true},{t:"Plata",dn:false}],hist:[{d:d(-900),p:150},{d:d(-300),p:180,km:84200},{d:d(-200)}]},{id:"f1",g:"fac",t:"cur",n:"Enel",d:d(4),p:120,rep:1},{id:"s1",g:"sub",t:"sub",n:"Netflix",p:50,c:"m",d:d(1),k:true},{id:"m1",g:"san",t:"med",n:"",d:d(5),rep:12},{id:"b1",g:"doc",t:"cb",n:"Card BT",d:d(6),rep:0},{id:"g7",g:"per",t:"prog",n:"PesteSapte",d:d(7)}]'

FAIL=fail-pregatire; step "Instalare curată"
calm
adb install "$kotlin_apk"
adb shell cmd locale set-app-locales $W --locales ro-RO
echo "Android $(adb shell getprop ro.build.version.sdk), navigare $(adb shell settings get secure navigation_mode)"
nav threebutton 0

empty_start() {
  start; ui find "Adaugă primul tău termen" >/dev/null
  for t in RCA ITP Factură Abonament Buletin "Zi de naștere" Altceva "Nu știi cu ce să începi?"; do ui find "$t" >/dev/null; done
  ui absent 'exemplu|Netflix|Spotify|Sală' --re; nothing_saved; sleep 5; look empty "Adaugă primul tău termen"
  ui tap Altceva; ui find "Termen nou" >/dev/null; sleep 1; shot empty-other # „+” nu acoperă „Altceva”
}
try empty_start "instalare curată: ecranul gol, fără exemple"

tut_rca() {
  local due f; due=$(D 24); seed 's.nt.ask=""'; ui tap RCA; ui find "Pentru ce mașină e RCA-ul?" >/dev/null; sleep 1; look tut-1 "Pentru ce mașină e RCA-ul?"
  next; ui find "Scrie numărul sau un nume pentru mașină." >/dev/null; over_kb "Scrie numărul sau un nume pentru mașină." "Continuă"; shot tut-1-missing
  write 1 Logan; hidekb; next; ui find "Până când e valabil?" >/dev/null; ui find "Data e scrisă pe polița RCA." >/dev/null
  next; ui find "Alege o dată." >/dev/null; shot tut-2-missing; pick $due; shot tut-2; next
  ui find "Așa arată în agendă" >/dev/null; sees "RCA · Logan, $(short $due)"; ui find "Mai ai 24 de zile. Numărătoarea se face singură." >/dev/null; ui find "Îți putem aminti cu 7 zile înainte." >/dev/null
  sees "Când se apropie, „Rezolvă”"; nothing_saved; sleep 1; look tut-3 "Așa arată în agendă"
  ui tap "Salvează în agendă"
  one="s.items.length===1 && s.items[0].g==='auto' && s.items[0].t==='rca' && s.items[0].n==='Logan' && s.items[0].d==='$due' && !('ex' in s.items[0]) && s.cars.length===1 && s.items[0].car===s.cars[0].id"
  chk "$one"; later tut-question
  ui card "RCA · Logan" Auto --scroll >/dev/null; sleep 5; shot tut-saved
  fresh; ui card "RCA · Logan" Auto --scroll >/dev/null; ui absent "Adaugă primul tău termen"; ui absent exemplu --has; chk "$one"
}
try tut_rca "tutorialul RCA, cu data aleasă cu degetul: un singur termen pe disc, fără „ex”, și după repornire"

back_diag() { # de scos după ce se află de ce se închide
  local m how i; adb shell su 0 ls -la /data/system_ce/0/snapshots /data/system_ce/0/ || true
  for how in key button slow gesture anim; do
    if [ $how = gesture ]; then nav gestural 2; else nav threebutton 0; fi
    adb shell settings put global animator_duration_scale $([ $how = anim ] && echo 1 || echo 0)
    seed ''; ui tap RCA; write 1 Logan; hidekb; next; pick "$(D 24)"; next; ui find "Pasul 3 din 3" >/dev/null; adb logcat -c
    for i in 1 2 3; do
      case $how in key) adb shell input keyevent 4;; gesture) adb shell input swipe 2 1200 600 1200 250;; *) adb shell input tap 259 2337;; esac
      if [ $how = slow ]; then sleep 8; else sleep 2; fi
      echo "DIAG $how $i: $(ui texts | grep -oE 'Pasul [0-9]|Adaugă primul' | paste -sd' ')"
    done
    adb logcat -d -v time | grep -iE 'BackPreview|BackAnim|OnBack|CoreBack|KEYCODE_BACK|ackNav' | tail -40
  done
}
try back_diag "ce face Înapoi"
adb shell settings put global animator_duration_scale 0

# Înapoi din telefon, pe Android 13+: cu butonul și cu gestul, câte un singur pas
tut_back() {
  local due m; due=$(D 24)
  for m in "threebutton 0" "gestural 2"; do
    nav $m; seed 's.nt.ask=""'; ui tap RCA; write 1 Logan; hidekb; next; pick $due; next; ui find "Pasul 3 din 3" >/dev/null
    echo "Cine primește Înapoi (${m% *}):"; adb shell dumpsys window windows | tr -d '\r' | grep -E 'Window #.*latimp|OnBackInvokedCallbackInfo' | head -8 || true
    sys_back "$m"; ui find "Pasul 2 din 3" >/dev/null; [ "$(value)" = $due ]
    sys_back "$m"; ui find "Pasul 1 din 3" >/dev/null; [ "$(ui edit 1 --text)" = Logan ]; hidekb; ui find "Pasul 1 din 3" >/dev/null
    sys_back "$m"; gone "Pasul 1 din 3"; ui find "Adaugă primul tău termen" >/dev/null; front | grep $W; nothing_saved; shot tut-back-${m% *}
  done
}
sys_back() { if [ "$1" = "gestural 2" ]; then adb shell input swipe 2 1200 600 1200 250; else ui tap Back --all; fi; sleep 2; }
try tut_back "Înapoi din telefon în tutorial: 3, 2, 1, închis, cu butonul și cu gestul"
nav threebutton 0

tut_lock() {
  local due; due=$(D 24); seed ''; ui find "Adaugă primul tău termen" >/dev/null; more; new_pin; ui tap "Agendă" --last
  ui tap RCA; write 1 Logan; hidekb; next; pick $due
  adb shell wm user-rotation lock 1; sleep 4; shot tut-landscape; [ "$(value)" = $due ]; adb shell wm user-rotation lock 0; sleep 4; ui find "Pasul 2 din 3" >/dev/null; shot tut-lock-2
  home; film tut-lock start; pad; covered; shot tut-pad; px hidden tut-lock-2.png tut-lock.mp4 25 tut-pad.png # 25: fundalul lansatorului, ca la fam_join
  pin 1234; gone "Introdu PIN-ul"; ui find "Pasul 2 din 3" >/dev/null; [ "$(value)" = $due ]; back; ui find "Pasul 1 din 3" >/dev/null; [ "$(ui edit 1 --text)" = Logan ]; hidekb
  home; snap tut-recents; px blank tut-recents.png
  # Android oprește aplicația la pasul 1: nimic pe jumătate
  closed; start; unlock; ui find "Adaugă primul tău termen" >/dev/null; nothing_saved
}
tut_lock_end() { adb shell wm user-rotation lock 0; }
try tut_lock "tutorialul rotit și blocat cu PIN la pasul 2: nimic la vedere, apoi totul la loc"
tut_lock_end

tut_bill() {
  local due; due=$(D 9); seed ''; ui tap "Factură"; ui find "Ce factură?" >/dev/null; ui find "Furnizor (opțional)" >/dev/null; sleep 1; shot bill-1
  ui tap "Altă factură"; gone "Furnizor (opțional)"; ui find Nume >/dev/null; next; ui find "Scrie un nume." >/dev/null; ui find "Pasul 1 din 3" >/dev/null; shot bill-missing; nothing_saved
  write 1 Gunoi; hidekb; next; ui find "Care e scadența?" >/dev/null; pick $due; next; sees "Gunoi, $(short $due)"; shot bill-3; ui tap "Salvează în agendă"
  chk "s.items.length===1 && s.items[0].g==='fac' && s.items[0].t==='xf' && s.items[0].n==='Gunoi' && s.items[0].d==='$due'"; ui card Gunoi Facturi --scroll >/dev/null
}
try tut_bill "„Altă factură” cere numele, apoi se salvează"

tut_others() {
  seed 's.items=[{id:"p11",g:"per",t:"prog",n:"Dentist",d:d(12)}]'; ui find Dentist >/dev/null; ui tap "Agendă" --last; ui find "Ce vezi" >/dev/null; sleep 1; ui tap '^Abonamente' --re
  ui find "Adaugă primul tău abonament" --scroll >/dev/null; sleep 1; shot empty-sub
  ui tap "Adaugă pas cu pas"; ui find "Ce abonament ai?" >/dev/null; write 1 Netflix; hidekb; shot sub-1; next; sees "Scrie prețul."; write 2 40; hidekb; next; pick "$(D 3)"; next; sees "Netflix, $(short "$(D 3)")"; ui tap "Salvează în agendă"
  chk 's.items.length===2 && f("Netflix").p===40 && f("Netflix").c==="m" && f("Dentist")'
  seed ''; ui tap "Zi de naștere"; ui find "A cui zi de naștere?" >/dev/null; write 1 Ana; hidekb; next; pick "$(D 5)"; next; sees "Ana, $(short "$(D 5)")"; ui find "În fiecare an, data trece singură la următoarea aniversare." >/dev/null; shot birthday-3; nothing_saved
}
try tut_others "abonamentul din filtrul gol și ziua de naștere"

profile() {
  seed 's.items=[{id:"p11",g:"per",t:"prog",n:"Dentist",d:d(12)}]'; ui find "Ce să urmărim pentru tine?" --scroll >/dev/null; sleep 5; shot prof-ask
  ui tap Alege; ui find "Ce ai în viața ta?" >/dev/null; ui tap "Am mașină"; ui tap "Am animal de companie"; sleep 1; look prof-sheet "Ce ai în viața ta?"; ui tap "Propune termenele"
  chk 'JSON.stringify(s.prof.sel)===JSON.stringify(["car","pet"])'; ui find "De completat" --scroll >/dev/null; sleep 5; look prof-list "De completat"
  ui tap "Nu: RCA" --scroll; chk 's.prof.skip.includes("auto:rca")'; gone "Adaugă: RCA"
  ui tap "Adaugă: ITP" --scroll; ui find "Termen nou" >/dev/null; ui find "Calculează data ITP" --scroll >/dev/null; shot prof-form
  put 's.items.push({id:"r1",g:"per",t:"prog",n:"Analize",d:d(40)},{id:"v1",g:"per",t:"prog",n:"Revizie",d:d(80)})'; start
  ui find '^De completat · [0-9]+ (de )?termene propuse$' --re --scroll >/dev/null; shot prof-row; ui tap '^De completat · ' --re; ui find "Ascunde lista" --scroll >/dev/null; shot prof-row-sheet
  ui tap "Ascunde lista"; chk 's.prof.hide===true'; gone '^De completat' --re
}
try profile "profilul: întrebarea, propunerile, „Nu”, „Adaugă”, rândul de la trei termene"

open_life() { ui tap "Adaugă un termen"; ui tap "Eveniment de viață"; ui find "Ce se schimbă în viața ta?" >/dev/null; sleep 1; }
life() {
  local x y; seed 's.nt.ask=""'; ui tap "Adaugă un termen"; ui find "Eveniment de viață" >/dev/null; sleep 1; shot life-menu; back
  open_life; ui find "Adaugă 5 termene" --scroll >/dev/null; look life-car "Adaugă 5 termene"; nothing_saved; ui tap "Adaugă 5 termene"
  car="(a=>a.map(x=>x.t).sort().join()==='imp,itp,rca,rev,rov' && new Set(a.map(x=>x.id)).size===5 && s.cars.length===1 && a.filter(x=>x.g==='auto').every(x=>x.car===s.cars[0].id && x.n==='Mașina mea') && a.find(x=>x.t==='imp').d==='$(($(date +%Y) + 1))-03-31')(s.items.filter(x=>x.g==='auto'||x.g==='fis'))"
  chk "s.items.length===5 && $car"; later life-question # întrebarea vine și după un eveniment pe agenda goală
  for t in RCA Rovinietă ITP Revizie; do ui card "$t · Mașina mea" Auto --scroll >/dev/null; done
  fresh; ui find "Adaugă un termen" >/dev/null; chk "s.items.length===5 && $car"; sleep 2; shot life-agenda
  # a doua oară: totul există deja, butonul nu face nimic
  open_life; ui find "există deja în agendă" >/dev/null; ui find "Adaugă 0 termene" --scroll >/dev/null; shot life-existing; ui tap "Adaugă 0 termene"; sleep 2; chk "s.items.length===5 && $car"
  # alt eveniment, cu butonul apăsat de două ori în aceeași clipă
  fresh; open_life; ui tap "Bebeluș"; read -r x y < <(ui find "Adaugă 4 termene" --scroll); adb shell "input tap $x $y & input tap $x $y; wait"; sleep 3
  baby='["Certificat de naștere","Cerere alocație","Control pediatru","Cerere concediu creștere copil"].every(n=>s.items.filter(x=>x.n===n).length===1)'
  chk "s.items.length===9 && $car && $baby"; fresh; ui find "Adaugă un termen" >/dev/null; sleep 2; chk "s.items.length===9 && $car && $baby"
  open_life; ui tap "Nuntă"; ui find "Data nunții $(D 60)" >/dev/null; ui find 'data a trecut$' --re >/dev/null; ui find "Adaugă 2 termene" --scroll >/dev/null; shot life-wedding # pașii trecuți ai nunții nu vin bifați
  ui tap "Adaugă 2 termene"; chk 's.items.length===11'
}
try life "„Mașină nouă” pe agenda goală: termenele o singură dată, și la a doua încercare, și după repornire"

fill() { # fill <numele câmpului> <text>: ca `write`, dar câmpul se caută după nume
  local i got; for i in 1 2 3; do ui tap "$1" --scroll; adb shell input keyevent 123 $(printf '67 %.0s' {1..25}); adb shell input text "${2// /%s}"; sleep 1; got=$(ui find "$1" --text); if [ "$got" = "$2" ]; then return 0; fi; echo "scris „$2”, citit „$got”"; done; return 1
}
open_form() { ui more "$1" --last; ui tap "Editează"; ui find "Pas nou" --scroll >/dev/null; }
steps() {
  seed "$WEEK"; tagged "ITP · Logan" "2/3 pași"; sleep 5; shot steps-tag
  open_form "ITP · Logan"; ui find "Programare la stație" --checked >/dev/null; if ui find Plata --checked --once 2>/dev/null; then echo "„Plata” e bifat din pornire"; false; fi; sleep 1; look steps-form "Programare la stație"
  ui tap Plata; ui find Plata --checked >/dev/null; chk 's.items.find(x=>x.id==="i1").ss[2].dn===true' # pe loc, fără „Salvează”
  ui tap "Pas nou" --scroll; over_kb "Pas nou"; top=$(kb_top); ui tap "Adaugă"; above $top "Scrie pasul"; adb exec-out screencap -p > steps-missing.png
  fill "Pas nou" "Sun la service"; ui tap "Adaugă"; chk 'f("Logan").ss.length===4 && f("Logan").ss[3].t==="Sun la service" && !f("Logan").ss[3].dn'; hidekb; sleep 1; shot steps-added
  ui tap "Salvează" --scroll; fresh; tagged "ITP · Logan" "3/4 pași"; open_form "ITP · Logan"; ui find Plata --checked >/dev/null; if ui find "Sun la service" --checked --once 2>/dev/null; then echo "pasul nou e bifat singur"; false; fi
  chk 'f("Logan").ss.map(x=>!!x.dn).join()==="true,true,true,false"'
  # un pas scris, dar neadăugat: trece peste rotire, iar „Salvează” îl adaugă odată cu restul formularului
  fill "Pas nou" "Iau actele"; hidekb; adb shell wm user-rotation lock 1; sleep 4; adb shell wm user-rotation lock 0; sleep 4; [ "$(ui find "Pas nou" --text --scroll)" = "Iau actele" ]
  ui tap "Salvează" --scroll; chk 'f("Logan").ss.length===5 && f("Logan").ss[4].t==="Iau actele" && f("Logan").hist.length===3'
  # propunerile tipului, pe un termen fără pași
  open_form "Card bancar · Card BT"; ui tap "+ Activează cardul" --scroll; chk 's.items.find(x=>x.id==="b1").ss[0].t==="Activează cardul"'; gone "+ Activează cardul"; sleep 1; shot steps-suggested
}
messages() { # mesajele formularului, cu tastatura deschisă
  local top; seed "$WEEK;s.items[1].ss=Array.from({length:11},(_,i)=>({t:'Pasul '+(i+1),dn:false}))"; ui find "Adaugă un termen" >/dev/null; open_form "ITP · Logan"; fill "Pas nou" "Fara loc"
  kb; sleep 1; top=$(kb_top); ui tap "+ Plata"; chk 'f("Logan").ss.length===12'; ui find "Un termen poate avea cel mult 12 pași." >/dev/null
  ui tap "Adaugă"; above $top "Pasul scris nu mai are loc. Scoate un pas sau șterge ce ai scris."; adb exec-out screencap -p > steps-no-room.png
  sleep 5; save_kb $top; above $top "Pasul scris nu mai are loc. Scoate un pas sau șterge ce ai scris."; chk 'f("Logan").ss.length===12 && !f("Logan").ss.some(x=>x.t==="Fara loc")'
  hidekb; [ "$(ui find "Pas nou" --text --scroll)" = "Fara loc" ] # ce e scris rămâne, foaia la fel
  seed "$WEEK"; ui find "Adaugă un termen" >/dev/null; ui tapin Netflix Detalii --last; ui find Nume >/dev/null; ui edit 1; adb shell input keyevent 123 $(printf '67 %.0s' {1..12}); kb; sleep 1; top=$(kb_top)
  save_kb $top; above $top "Completează numele și prețul"; adb exec-out screencap -p > form-bad-name.png; chk 'f("Netflix").p===50'
}
try messages "„Pasul scris nu mai are loc” și un câmp greșit: mesajul stă deasupra tastaturii, foaia rămâne"
try steps "pașii: bifa rămâne după repornire, pasul nou, mesajul deasupra tastaturii, propunerile"
tut_lock_end

days_said() { node -e 'const n=[0,1,2,0,1,1,1];console.log("Termene pe zile: "+n.map((c,i)=>c?new Intl.DateTimeFormat("ro",{weekday:"long",timeZone:"UTC"}).format(new Date(Date.now()+i*864e5))+" "+c:"").filter(Boolean).join(", "))'; }
week() {
  local monday; monday=$(date -d "-$(($(date +%u) - 1)) days" +%F)
  seed "$WEEK"; ui find "Săptămâna ta" --scroll >/dev/null; sleep 5; look week-top "Săptămâna ta"; ui find "6 termene în următoarele 7 zile, 50 lei de plătit pe abonamente." --scroll >/dev/null
  ui find "$(days_said)" --scroll >/dev/null; ui find "Cea mai plină zi" --has --scroll >/dev/null; sleep 1; look week-bars "$(days_said)"
  for c in "6 ^termene" "170 ^lei de plătit" "1 ^zi de naștere"; do ui card "${c%% *}" "${c#* }" --scroll >/dev/null; done
  # butoanele: unul duce la card, celălalt deschide „Rezolvă”
  if ui card "Curent · Enel" '120 lei' --once 2>/dev/null; then echo "cardul era deja la vedere, saltul nu s-ar vedea"; false; fi
  ui tapin "Cea mai plină zi" "Curent · Enel"; sleep 1; centred "Curent · Enel" '120 lei'; shot week-jump
  fresh; ui tapin "Cea mai plină zi" "Rezolvă: ITP · Logan"; ui find "Ce riști" >/dev/null; sleep 1; shot week-solve; back
  # clipirea cardului, cu animațiile pornite
  adb shell settings put global animator_duration_scale 1; fresh; read -r x y < <(ui tapin "Cea mai plină zi" "Curent · Enel" --dry); film week-flash adb shell input tap $x $y; adb shell settings put global animator_duration_scale 0
  fresh; ui tap "Ascunde rezumatul săptămânii" --scroll; gone "Săptămâna ta"; chk "s.wkd==='$monday'"; fresh; ui find "Adaugă un termen" >/dev/null; sleep 2; ui absent "Săptămâna ta"; ui find Netflix --scroll >/dev/null; ui absent "Săptămâna ta"
}
week_end() { adb shell settings put global animator_duration_scale 0; }
try week "„Săptămâna ta”: barele, cifrele, butoanele, închiderea până luni"
week_end

week_sheet() {
  seed "$WEEK;s.nt.wk=false"; ui find "Adaugă un termen" >/dev/null; sleep 2; ui absent "Săptămâna ta"; ui tap "Mai mult" --last; ui tap "Notificări" --has --scroll
  ui tap "Rezumat săptămânal" --has --scroll; chk 's.nt.wk===true'; ui find "Vezi cum arată" --scroll >/dev/null; sleep 1; shot week-row; ui tap "Vezi cum arată" --scroll; ui find "$(days_said)" >/dev/null; sleep 1; look week-sheet "$(days_said)"
  ui tapin "Cea mai plină zi" "Curent · Enel"; sleep 1; centred "Curent · Enel" '120 lei' # a ieșit din Mai mult
  ui tap "Mai mult" --last; ui tap "Notificări" --has --scroll; ui tap "Vezi cum arată" --scroll; ui tapin "Cea mai plină zi" "Rezolvă: ITP · Logan"; ui find "Ce riști" >/dev/null
  seed 's.nt.wk=true'; ui tap "Mai mult" --last; ui tap "Notificări" --has --scroll; ui tap "Vezi cum arată" --scroll; ui find "Niciun termen în următoarele 7 zile." >/dev/null; sleep 1; shot week-none
}
try week_sheet "rezumatul din Notificări: comutatorul, foaia, butoanele ei"

year() {
  local y x1 y1 x2 y2; y=$(date +%Y)
  seed "$WEEK;s.nt.wk=false;const Y=String(new Date().getUTCFullYear());s.items[1].hist=[{d:d(-900),p:150},{d:Y+'-01-01',p:180},{d:d(0)}];s.ch={m:{[Y+'-02']:{t:'Olărit'},[Y+'-05']:{t:'Drumeție'}}};s.tl=[{id:'t1',k:'loc',n:'Bran',dn:true}]"
  ui tap "Mai mult" --last; ui find "Anul tău în LaTimp" --scroll >/dev/null; sleep 1; shot year-row; ui tap "Anul tău în LaTimp"; ui find "Anul tău în LaTimp, $y" >/dev/null; sleep 1; look year "Copiază rezumatul"
  read -r x1 y1 x2 y2 < <(ui find "Copiază rezumatul" --box); px contrast year-night.png $((x1 - 60)) $(((y1 + y2) / 2)) 20 $(((y1 + y2) / 2)) 2; px contrast year.png $((x1 - 60)) $(((y1 + y2) / 2)) 20 $(((y1 + y2) / 2)) 3 # butonul se deosebește de foaie
  ui tap "Copiază rezumatul"; ui find "Rezumat copiat" >/dev/null; sees "Anul meu în LaTimp, $y: 2 termene rezolvate, 2 lucruri noi încercate, 1 bifat din listele de încercat, 600 lei economisiți pe an." --all; shot year-copied # previzualizarea lui Android arată ce e în clipboard
  seed 's.items=[{id:"p11",g:"per",t:"prog",n:"Dentist",d:d(12)}]'; ui tap "Mai mult" --last; ui tap "Anul tău în LaTimp" --scroll; ui card 0 'termene rezolvate' >/dev/null; sleep 1; shot year-empty; back
  ui tap "Agendă" --last; ui find Dentist >/dev/null; ui tap "Mai mult" --last; ui tap '^Banii mei' --re; sleep 2; look money-empty "Banii mei" # aceeași culoare de buton, pe ecranul gol al banilor
}
try year "„Anul tău”: cifrele, copierea, butonul principal noaptea"

car_cost() { seed "$WEEK;s.nt.wk=false"; ui tap "Agendă" --last; ui find "Ce vezi" >/dev/null; sleep 1; ui tap '^Auto' --re; ui find '180 lei' --has --scroll >/dev/null; sleep 1; shot car-cost; }
try car_cost "costul mașinii sub numele ei"

# tight <nume>: aceleași ecrane, strâmte; capturile se privesc, iar drumul până la capăt dovedește că butoanele se pot atinge
tight() {
  seed ''; ui find "Adaugă primul tău termen" >/dev/null; sleep 5; shot $1-empty; ui tap "Nu știi cu ce să începi?" --scroll; ui find "Ce ai în viața ta?" >/dev/null; sleep 1; shot $1-prof; back; shot $1-empty-2
  fresh; ui tap Altceva --scroll; ui find "Termen nou" >/dev/null
  fresh; ui tap Abonament --scroll; ui find "Ce abonament ai?" >/dev/null; write 1 Netflix; write 2 40; hidekb; sleep 1; shot $1-tut-1; next; ui find "Când e următoarea plată?" --scroll >/dev/null; pick "$(D 3)"; shot $1-tut-2; next
  ui find "Așa arată în agendă" >/dev/null; sleep 1; shot $1-tut-3; ui tap "Salvează în agendă" --scroll; chk 's.items.length===1 && f("Netflix").p===40'
  seed "$WEEK"; ui find "Săptămâna ta" --scroll >/dev/null; sleep 5; shot $1-week-1; up; shot $1-week-2; up; shot $1-week-3; ui tapin "Cea mai plină zi" "Curent · Enel"; ui card "Curent · Enel" '120 lei' >/dev/null
  fresh; tagged "ITP · Logan" "2/3 pași"; open_form "ITP · Logan"; ui find "Pas nou" --scroll >/dev/null; sleep 1; shot $1-steps; ui tap "+ " --has --once 2>/dev/null || true; fill "Pas nou" "Sun la service"; ui tap "Adaugă"; chk 'f("Logan").ss.length===4'
  seed "$WEEK;s.nt.wk=false"; ui tap "Mai mult" --last; ui tap "Anul tău în LaTimp" --scroll; ui find "Copiază rezumatul" --scroll >/dev/null; sleep 1; shot $1-year
}
narrow() { adb shell wm density 540; sleep 3; tight narrow; } # 1080 px la 540 dpi = 320 dp
try narrow "la 320 dp"
adb shell wm density reset
large() { adb shell settings put system font_scale 2.0; sleep 3; tight large; }
try large "cu cel mai mare text al telefonului"
both() { adb shell wm density 540; sleep 3; seed 's.items=[{id:"p11",g:"per",t:"prog",n:"Dentist",d:d(12)}];s.prof={sel:["house","pet"],skip:[],hide:false}'; ui find "De completat" --scroll >/dev/null; up; shot both-prof; ui tap "Adaugă: Deparazitare" --scroll; ui find "Termen nou" >/dev/null; }
try both "propunerile la 320 dp cu cel mai mare text"
adb shell wm density reset; adb shell settings put system font_scale 1.0; sleep 3

english() {
  adb shell cmd locale set-app-locales $W --locales en-US; seed ''; ui find "Add your first due date" >/dev/null; sleep 5; shot en-empty
  ui tap "Add a due date"; ui tap "Life event"; ui find "What's changing in your life?" >/dev/null; ui tap Baby; ui find "Birth certificate" >/dev/null; sleep 1; shot en-life; ui tap "Add 4 dates" --scroll
  chk 's.items.length===4 && f("Certificat de naștere")' # în agendă rămân numele românești, ca pe site
  seed "$WEEK"; ui find "Your week" --scroll >/dev/null; up; shot en-week; fresh; ui tap More --last; ui tap "Your year in LaTimp" --scroll; sleep 2; shot en-year
}
try english "în engleză"
adb shell cmd locale set-app-locales $W --locales ro-RO

# instalare nouă, fără nimic semănat: un termen din tutorial, ora memento-ului trece, omul se întoarce în aplicație
missed() {
  local due t; adb uninstall $W >/dev/null; adb install "$kotlin_apk"; adb shell cmd locale set-app-locales $W --locales ro-RO
  adb shell settings put global auto_time 0; due=$(D 9); start; ui tap "Zi de naștere"; write 1 Ana; hidekb; next; pick $due; next; ui tap "Salvează în agendă"; later
  chk "s.onb===true && s.nl>Date.now()-300000 && s.items.length===1 && s.items[0].d==='$due' && !(s.nh||[]).length"
  t=$(TZ=$(adb shell getprop persist.sys.timezone | tr -d '\r') date -d "$(D 2) 09:00" +%s); closed; clock $((t + 1800)); closed; start
  ui find "LaTimp · acum" --has >/dev/null; adb exec-out screencap -p > missed-banner.png; sees "Termenul e în 7 zile"; chk 's.nh.length===1 && s.nh[0].t==="Ana" && s.onb===true'
  sleep 7; ui tap "Mai mult" --last; ui tap "Notificări" --has --scroll; ui find "Ultimele notificări" --scroll >/dev/null; ui find Ana --scroll >/dev/null; sleep 1; shot missed-list
}
missed_end() { stop_app; adb shell su 0 date -u "@$(date +%s)" >/dev/null; curl -sf -X POST $FAKE/_clock -d "{\"now\":$(date +%s)}" >/dev/null; adb shell settings put global auto_time 1; }
try missed "instalare nouă: memento-ul trecut vine ca banner și rămâne în „Ultimele notificări”"
missed_end

no_crash() { gate; }
try no_crash "fără ANR sau crash până aici"

upgrade() {
  adb uninstall $W; old_app
  # exemplele sunt ale aplicației vechi, puse de ea la prima pornire; termenul adevărat se salvează cu funcția ei
  node android/tools/webview.mjs 9222 "(async()=>{for(let i=0;i<40&&!(typeof S!=='undefined'&&S.items&&S.items.length);i++)await new Promise(r=>setTimeout(r,500));if(S.items.filter(x=>x.ex).length!==3)throw new Error('exemplele: '+JSON.stringify(S.items));S.items.splice(1,0,{id:'real1111',g:'per',t:'prog',n:'Dentist',d:'$(D 12)',rep:0,note:'etaj 2'});save();await new Promise(r=>setTimeout(r,1000));return localStorage.getItem('buzunar.v2')})()" | tee old.tmp
  node -e 'const s=JSON.parse(require("fs").readFileSync("old.tmp","utf8"));process.exit(s.items.length===4&&s.items.filter(x=>x.ex).length===3?0:1)'; rm old.tmp
  sleep 3; adb exec-out screencap -p > upgrade-old.png; closed; adb forward --remove tcp:9222; is_offline
  adb install -r "$kotlin_apk"; online; adb logcat -c; adb shell cmd locale set-app-locales $W --locales ro-RO; start
  ui card Dentist Programare --scroll >/dev/null; sleep 5; shot upgrade; ui absent 'Netflix|Spotify|Sală|exemplu' --re
  open_form Dentist; ui tap "Salvează" --scroll # exemplele se scot la fiecare încărcare; de pe disc pleacă odată cu prima schimbare
  only="s.items.length===1 && s.items[0].id==='real1111' && s.items[0].d==='$(D 12)' && s.items[0].note==='etaj 2' && !('ex' in s.items[0])"
  chk "$only"; fresh; ui card Dentist Programare --scroll >/dev/null; chk "$only"; gate
}
try upgrade "peste aplicația veche cu exemplele ei: dispar doar ele, termenul adevărat rămâne"
verdict
