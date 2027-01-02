#!/bin/bash
# Proba 5a pe emulator: „Timp liber” (ideile, salvatele, listele, weekendul, provocarea lunii). Ideile din panou vin de la serverul fals (`/_content`); la sfârșit, actualizarea peste aplicația veche.
# Pornește de la o instalare curată. Pașii sunt independenți: fiecare își scrie agenda (`seed`) și conținutul panoului (`panel`), iar unul picat își lasă diagnosticul (fail-<pas>*).
# Capturile se compară cu ochiul cu android/docs/ref/5a/.
set -eE
. .github/android-common.sh
SECRET='Idee[A-Z]|^Idei|DetaliuProbei|Salvate|Ce ai făcut nou|FaptaMea|Provoc|Agend'
DET="Detalii (opțional)" IDEA='^Idee[A-Z]' HOME_TITLE="Idei · Seară în doi"
MONTH=$(date +%Y-%m)
# panoul: 120 de idei, câte 30 de categorie. Din patru la rând: două sunt în casă și două în parc; una din două e gratis, cealaltă costă 200 de lei
node -e '
const c=[["Acasă","Acasa"],["Afară","Afara"],["Cu cineva","Cineva"],["Pentru mine","Mine"]];
const fallback_ideas=c.flatMap(([k,n])=>Array.from({length:30},(_,i)=>`${k} | Idee${n}${10+i} | ${i%4<2?"În bucătărie, cu ce ai prin casă.":"Prin parc, la aer curat."} | ${i%2?"~200 lei":"gratis"}`));
const challenge={month:process.argv[1],title:"Patinoar",text:"Mergi o dată la patinoar luna asta.",steps:["Alege un patinoar","Ia mănuși"]};
const try_lists=[{name:"Filme bune",items:["Dune","Arrival","Blade Runner 2049"]}];
const w=(f,x)=>require("fs").writeFileSync(f,JSON.stringify(x));w("panel.json",{fallback_ideas,challenge,try_lists});w("panel-lists.json",{challenge,try_lists})' "$MONTH"
panel() { curl -sf -X POST $FAKE/_content -d "@${1:-panel.json}" >/dev/null; }
no_panel() { post _content '{}'; }
config_read() { lchk "l.slice($1).some(x=>x.p==='/rest/v1/app_config'&&x.s===200)"; sleep 1; } # conținutul panoului a ajuns în aplicație
free_tab() { ui tap "Timp liber" --last >/dev/null; ui find "Idei și planuri" >/dev/null; }
# free '<expresie JS care schimbă s>': agenda asta, panoul citit, fila „Timp liber”
free() { local m; m=$(log_size); seed "$1"; config_read $m; free_tab; }
saved_seg() { to_top; ui tap '^Salvate' --re >/dev/null; ui find "Colecția ta" --has >/dev/null; }
to_top() { local i; for i in $(seq 15); do adb shell "input swipe 540 800 540 1900 120; input swipe 540 800 540 1900 120; input swipe 540 800 540 1900 120"; sleep 1; if ui find '^(Idei și planuri|Ideas and plans)$' --re --once >/dev/null 2>&1; then return 0; fi; done; echo "pagina nu a ajuns sus"; return 1; }
# details <text>: scris în „Detalii”, cu tastatura rămasă deschisă
details() {
  local i got; to_top; for i in 1 2 3; do
    ui tap "$DET" --last --scroll >/dev/null; kb; adb shell input keyevent 123 $(printf '67 %.0s' {1..60}); adb shell input text "${1// /%s}"; sleep 1
    got=$(ui edit last --text --once || true); if [ "$got" = "$1" ]; then return 0; fi; echo "scris „$1”, citit „$got”"; hidekb; to_top
  done; return 1
}
# kb_tap <text>: butonul se atinge cu tastatura deschisă; pagina se derulează deasupra ei
kb_tap() {
  local i b top; kb; sleep 1; top=$(kb_top); for i in $(seq 12); do
    b=$(ui find "$1" --box --once 2>/dev/null || true); if [ -n "$b" ] && [ "${b##* }" -lt $((top - 5)) ]; then kb_shown; ui tap "$1" --once; return 0; fi
    adb shell input swipe 540 $((top * 6 / 10)) 540 $((top * 6 / 10 - 400)) 400; sleep 1
  done; echo "„$1” nu ajunge deasupra tastaturii"; return 1
}
# in_view <titlul rezultatelor> [regex idee]: fără nicio derulare și fără tastatură, titlul stă întreg sub insulă, iar prima idee deasupra barei de jos
in_view() {
  local t i c b; sleep 2; if kb_shown; then echo "tastatura e tot deschisă peste răspuns"; return 1; fi
  t=$(ui find "$1" --box); i=$(ui find "Nimic de rezolvat" --box); b=$(ui find "Timp liber" --last --box); c=$(ui front "${2:-$IDEA}" --box)
  echo "insula $i; „$1” $t; prima idee $c; bara de jos $b"
  [ "$(cut -d' ' -f2 <<<"$t")" -ge "$(cut -d' ' -f4 <<<"$i")" ]; [ "$(cut -d' ' -f4 <<<"$c")" -lt "$(cut -d' ' -f2 <<<"$b")" ]
}
name() { grep -oE 'Idee[A-Z][a-z]+[0-9]+' <<<"$1" | head -1; }
# next_card: cartonașul următor, tras pe cel din față
next_card() { local x y t; read -r x y t < <(ui front "${1:-$IDEA}"); adb shell input swipe 900 $y 280 $y 200; sleep 1.5; } # peste jumătate de cartonaș: ajunge la următorul și fără avânt
# deck [regex]: toate ideile primite, trecând prin carusel, în DECK (titlu, text, etichete)
deck() {
  local i x y t prev=; DECK=(); for i in 1 2 3 4 5 6 7 8; do
    read -r x y t < <(ui front "${1:-$IDEA}"); if [ "$t" = "$prev" ]; then break; fi; DECK+=("$t"); prev=$t; next_card "${1:-$IDEA}"
  done; printf 'idee: %s\n' "${DECK[@]}"; [ "$(printf '%s\n' "${DECK[@]}" | sort | uniq -d | grep -c .)" = 0 ]
}
# each <regex>: toate ideile din DECK se potrivesc
each() { local t; for t in "${DECK[@]}"; do if [[ ! $t =~ $1 ]]; then echo "„$t” nu respectă /$1/"; return 1; fi; done; }
any() { local t; for t in "${DECK[@]}"; do if [[ $t =~ $1 ]]; then return 0; fi; done; echo "nicio idee cu /$1/"; return 1; }
# states: „stare|text” pentru nodurile cu stare, cum le citește TalkBack
states() { adb shell CLASSPATH=/data/local/tmp/nodes.jar app_process / Nodes | tr -d '\r'; }
# place <k> <n> <titlu>: cartonașul cu titlul spune „k din n”
place() { states > states.tmp; grep -F "$1 din $2|" states.tmp | grep -F "$3" || { echo "nu spune „$1 din $2” la $3:"; cat states.tmp; return 1; }; }

FAIL=fail-pregatire; step "Instalare curată; cititorul de stări"
calm; adb install "$kotlin_apk"; adb shell cmd locale set-app-locales $W --locales ro-RO
mkdir nodes.tmp; javac --release 11 -cp "$(ls -d "$ANDROID_HOME"/platforms/android-3[0-9]/android.jar | tail -1)" -d nodes.tmp android/tools/Nodes.java
"$(ls -d "$ANDROID_HOME"/build-tools/*/ | tail -1)d8" --min-api 30 --output nodes.tmp nodes.tmp/Nodes.class 2>&1 | grep -v Warning || true; (cd nodes.tmp; zip -q nodes.jar classes.dex); adb push nodes.tmp/nodes.jar /data/local/tmp/nodes.jar >/dev/null
echo "Android $(adb shell getprop ro.build.version.sdk)"

ideas() {
  local a b; panel; free ''; ui absent 'Lângă mine|Cadouri|[Ii]nteligen|[Vv]ot' --re; ui absent "Nu e ce cauți?"; sleep 1; shot ideas
  details DetaliuProbei; over=$(ui edit last --box); [ "${over##* }" -le "$(kb_top)" ]; ui absent "$HOME_TITLE"; shot ideas-keyboard # scrie în câmp, deasupra tastaturii
  adb shell input swipe 540 $(($(cut -d' ' -f2 <<<"$over") + 40)) 540 500 500; sleep 1; echo "câmpul, înainte și după o derulare pornită chiar de pe el: $over; $(ui edit last --box --once 2>/dev/null || echo "ieșit din ecran")"
  kb_tap "Dă-mi idei"; in_view "$HOME_TITLE"; shot ideas-results; place 1 6 "$(name "$(ui front "$IDEA")")"; deck; [ ${#DECK[@]} = 6 ]; each IdeeAcasa; a=$(printf '%s\n' "${DECK[@]}" | grep -oE 'IdeeAcasa[0-9]+' | sort)
  to_top; ui tap "Dă-mi idei" --scroll; in_view "$HOME_TITLE"; deck; [ ${#DECK[@]} = 6 ]; b=$(printf '%s\n' "${DECK[@]}" | grep -oE 'IdeeAcasa[0-9]+' | sort); echo "comune: [$(comm -12 <(echo "$a") <(echo "$b"))]"; [ -z "$(comm -12 <(echo "$a") <(echo "$b"))" ]
  to_top; [ "$(ui edit last --text --once 2>/dev/null || { up; ui edit last --text; })" = DetaliuProbei ]; fresh; free_tab; ui absent "$HOME_TITLE"; nothing_saved # ce e scris nu ajunge pe disc
}
try ideas "120 de idei din panou: șase odată, a doua oară altele; răspunsul vine la vedere, cu tastatura închisă"

filters() {
  local y; panel; free ''; ui tap "Dă-mi idei" --scroll; ui find "$HOME_TITLE" >/dev/null; deck; if each gratis 2>/dev/null && each bucătărie 2>/dev/null; then echo "toate erau deja gratis și în casă"; false; fi # fără filtre vin amestecate
  to_top; ui tap Ajustează --scroll; ui tap Ploaie --scroll; ui tap "Buget, Orice buget" --scroll; sleep 1; shot filters-budget; ui tap Gratis; ui find "Buget, Gratis" >/dev/null; shot filters; to_top; ui find "Ajustează · 1" --scroll >/dev/null
  ui tap "Dă-mi idei" --scroll; in_view "$HOME_TITLE"; deck; each IdeeAcasa; each gratis; each bucătărie; [ ${#DECK[@]} -ge 3 ]
  # altă categorie: doar ideile ei, tot cu filtrele
  to_top; ui tap Afară --scroll; ui find "Excursie de o zi" >/dev/null; ui tap "Dă-mi idei" --scroll; in_view "Idei · Plimbare"; deck; each IdeeAfara; each gratis; each bucătărie; ui find "Evenimente reale" --scroll >/dev/null; sleep 1; shot events
  # „Ce spun”: formulări, fără „Ajustează”
  to_top; y=$(ui find Afară --scroll | cut -d' ' -f2); adb shell input swipe 900 $y 200 $y 300; sleep 1; ui tap "Ce spun"; ui absent "^Ajustează" --re; ui tap "Dă-mi idei" --scroll; ui find "Scurt și cald" --has >/dev/null; shot say
}
try filters "vremea, bugetul și categoria alese se respectă"

# small <textul butonului>: cu tastatura deschisă în „Detalii”, butonul aduce răspunsul la vedere
small_end() { adb shell wm size reset; adb shell wm density reset; sleep 3; }
small() {
  local t; panel; adb shell wm size 1080x2100; adb shell wm density 480; sleep 3; free ''; details abc; shot small-keyboard; ui absent "$HOME_TITLE"; kb_tap "Dă-mi idei"; in_view "$HOME_TITLE"; shot small-results
  details abcd; kb_tap "Mai ieftin"; in_view "$HOME_TITLE"; shot small-cheap; deck; each 'gratis'; to_top; ui find "Buget, Sub 150 lei" --scroll >/dev/null # fără cele de 200 de lei
  details abcde; kb_tap "Surprinde-mă"; sleep 2; t=$(ui find '^Idei · ' --re --text); echo "„Surprinde-mă”: $t"; in_view "$t"; shot small-any
  details abcdef; kb_tap "Idei pentru weekend"; t=$(ui find '^Idei · ' --re --text); in_view "$t"; shot small-weekend
}
try small "360 x 700 dp, cu tastatura deschisă: „Dă-mi idei”, „Mai ieftin”, „Surprinde-mă” și weekendul aduc răspunsul la vedere"
small_end

own() {
  local own='^(Cort din|Atelier de pizza|Seară de jocuri de)'; stop_app; adb shell pm clear $W; adb shell cmd locale set-app-locales $W --locales ro-RO; offline; start; ui find "Adaugă primul tău termen" >/dev/null; free_tab
  ui tap "Dă-mi idei" --scroll; in_view "$HOME_TITLE" "$own"; deck "$own"; [ ${#DECK[@]} = 3 ]; place 3 3 "$(cut -c1-12 <<<"${DECK[2]}")"; shot own; nothing_saved; online
  no_panel; free ''; ui tap "Dă-mi idei" --scroll; deck "$own"; [ ${#DECK[@]} = 3 ] # și cu rețea, dar cu panoul gol
}
net_end() { online; }
try own "fără niciun conținut din panou, nici internet: cele trei idei ale aplicației"
net_end

# rests <titlu>: cartonașul din față e acesta și stă la mijloc; centred <margini> [stânga] [abatere]: marginea titlului, de la un cartonaș aflat la mijloc (82% din lățimea fără margini, plus 16 dp)
rests() { local b t; t=$(name "$(ui front "$IDEA")"); b=$(ui front "$IDEA" --box); echo "în față: $t, $b"; [ "$t" = "$1" ]; centred "$b"; }
centred() { local l=$((${1%% *} - ${2:-174})); [ ${l#-} -le ${3:-6} ]; }
# flick <x> <x2> <titlu de acum> <titlu așteptat>: scurt (sub jumătate) și repede; emulatorul ocupat poate pierde avântul, și atunci revine pe același; niciodată între ele și niciodată altul
flick() { local i t; for i in 1 2 3 4 5; do adb shell input swipe $1 $y $2 $y 120; sleep 1.5; centred "$(ui front "$IDEA" --box)"; t=$(name "$(ui front "$IDEA")"); echo "mișcare scurtă $i: $t"; if [ "$t" = "$4" ]; then return 0; fi; [ "$t" = "$3" ]; done; return 1; }
carousel() {
  local x y t n b i; panel; free ''; ui tap "Dă-mi idei" --scroll; in_view "$HOME_TITLE"; deck; for i in 0 1 2 3 4 5; do T[$i]=$(name "${DECK[$i]}"); done
  y=$(ui front "$IDEA" | cut -d' ' -f2); for i in 1 2 3 4 5 6; do adb shell input swipe 280 $y 900 $y 200; sleep 1; done; [ "$(name "$(ui front "$IDEA")")" = "${T[0]}" ]
  next_card; rests "${T[1]}"; place 2 6 "${T[1]}"; shot carousel-2
  read -r x y t < <(ui front "$IDEA")
  # încet, sub jumătate: cu degetul încă pe ecran stă între cartonașe (deci verificarea prinde o oprire greșită), ridicat se întoarce
  adb shell "input motionevent DOWN 800 $y; for d in 770 740 710 680 650 620 590; do input motionevent MOVE \$d $y; done"; sleep 1; b=$(ui front "$IDEA" --box); echo "cu degetul pe ecran: $b"; if centred "$b"; then echo "cartonașul nu s-a mișcat după deget"; false; fi
  adb shell input motionevent UP 590 $y; sleep 1; rests "${T[1]}"
  adb shell input swipe 850 $y 250 $y 1500; sleep 1; rests "${T[2]}" # încet, peste jumătate: următorul
  flick 750 430 "${T[2]}" "${T[3]}" # scurt și repede: tot următorul, doar unul
  flick 430 750 "${T[3]}" "${T[2]}"; place 3 6 "${T[2]}"
  turn 1; for i in 1 2 3 4; do adb shell input swipe 1200 400 1200 900 200; done; for i in 1 2 3 4 5 6 7 8; do if ui front "$IDEA" --once >/dev/null 2>&1; then break; fi; adb shell input swipe 1200 850 1200 550 400; sleep 1; done
  b=$(ui front "$IDEA" --box); t=$(name "$(ui front "$IDEA")"); echo "culcat, în față: $t, $b"; shot carousel-landscape; [ "$t" = "${T[2]}" ]; centred "$b" 292 130 # decupajul camerei mută puțin mijlocul
  turn 0; to_top; ui find "Nu e ce cauți?" --scroll >/dev/null; rests "${T[2]}"; ui tap "Agendă" --last; sleep 1; free_tab; ui find "Nu e ce cauți?" --scroll >/dev/null; rests "${T[2]}"
}
carousel_end() { adb shell wm user-rotation lock 0; }
try carousel "caruselul: tras încet sau repede se oprește pe un cartonaș; „2 din 6” pentru TalkBack; rotirea și fila îl păstrează"
carousel_end

saved() {
  local t u due first; panel; due=$(D 7); free ''; ui tap "Dă-mi idei" --scroll; ui find "$HOME_TITLE" >/dev/null; t=$(name "$(ui front "$IDEA")"); ui tap "Salvează: $t"; ui find "Salvată: $t" >/dev/null; chk "s.saved.length===1 && s.saved[0].t==='$t' && s.saved[0].d && s.saved[0].ts>1e12"
  next_card; u=$(name "$(ui front "$IDEA")"); ui tap "Salvează: $u"; chk "s.saved.map(x=>x.t).join()==='$u,$t'"; shot saved-results; first=$(disk | node -e 'console.log(JSON.stringify(JSON.parse(require("fs").readFileSync(0,"utf8")).saved))')
  fresh; free_tab; ui find "Salvate 2" >/dev/null; chk "JSON.stringify(s.saved)==='$first'"; saved_seg; ui find "^$t" --re --scroll >/dev/null; shot saved-after-restart
  # în agendă: formularul completat, nimic pe disc fără „Salvează”
  ui tap "Pune în agendă: $t" --scroll; ui find "Termen nou" >/dev/null; [ "$(ui edit "Nume sau titlu" --text)" = "$t" ]; ui find "$due" --scroll >/dev/null; sleep 1; shot saved-form; nothing_saved; back; gone "Termen nou"; nothing_saved
  ui tap "Pune în agendă: $t" --scroll; ui find "Termen nou" >/dev/null; for i in 1 2 3 4; do up 600; done; ui tap "Salvează" --scroll; chk "s.items.length===1 && s.items[0].n==='$t' && s.items[0].g==='per' && s.items[0].t==='ev' && s.items[0].d==='$due' && s.saved.length===2"
  # „Șterge” și „Anulează”: revine pe locul ei, cu tot ce avea; fără „Anulează” rămâne ștearsă
  fresh; free_tab; saved_seg; ui tap "Șterge: $u" --scroll; undo saved-undo "Idee ștearsă"; chk "JSON.stringify(s.saved)==='$first'"; fresh; chk "JSON.stringify(s.saved)==='$first'"
  free_tab; saved_seg; ui tap "Șterge: $u" --scroll; chk "s.saved.length===1 && s.saved[0].t==='$t'"; sleep 7; ui absent "Anulează"; fresh; chk 's.saved.length===1'; free_tab; ui find "Salvate 1" >/dev/null
}
# undo <captură> <mesaj>: bara stă întreagă deasupra barei de jos; „Anulează” se atinge după o singură privire, că ține doar 5 s
undo() {
  local x y; ui texts > undo.tmp; adb exec-out screencap -p > $1.png
  read -r x y < <(node -e 'const l=require("fs").readFileSync("undo.tmp","utf8").split("\n"),box=t=>l.filter(r=>r.includes(`text="${t}"`)).map(r=>r.match(/\[(.*?)\]/)[1].split(",").map(Number)).at(-1),[m,u,b]=[process.argv[1],"Anulează","Timp liber"].map(box);console.error("mesajul",m,"Anulează",u,"bara",b);if(!m||!u||!b||Math.max(m[3],u[3])>=b[1])process.exit(1);console.log((u[0]+u[2])>>1,(u[1]+u[3])>>1)' "$2"); [ -n "$y" ]; adb shell input tap $x $y
}
try saved "salvate: rămân după repornire; „Pune în agendă” salvează abia la „Salvează”; „Șterge” și „Anulează”"

SIXTY='s.saved=Array.from({length:60},(_,i)=>({t:"IdeeVeche"+(10+i),d:"Un text obișnuit, pe un rând sau două, ca la ideile primite.",c:i%2?"~40 lei":"gratis",m:"",ts:i+1}))'
saved_full() {
  local t; panel; free "$SIXTY"; ui find "Salvate 60" >/dev/null; ui tap "Dă-mi idei" --scroll; ui find "$HOME_TITLE" >/dev/null; t=$(name "$(ui front "$IDEA")"); ui tap "Salvează: $t"; ui find "Ai 60 de idei salvate. Șterge câteva." >/dev/null; adb exec-out screencap -p > saved-full.png
  sleep 2; ui find "Salvează: $t" >/dev/null; chk "s.saved.length===60 && !s.saved.some(x=>x.t==='$t')"
  saved_seg; ui tap "Șterge: IdeeVeche10" --scroll; chk 's.saved.length===59'; to_top; ui tap '^Idei$' --re; ui find "Salvează: $t" --scroll >/dev/null; sleep 6; ui tap "Salvează: $t" --scroll; chk "s.saved.length===60 && s.saved[0].t==='$t'" # cu loc, aceeași idee se salvează
}
try saved_full "60 de idei salvate: următoarea e refuzată cu mesaj, iar după o ștergere intră"

# row <nume>: mijlocul rândului din listă
row() { ui find "$1" "${@:2}"; }
lists() {
  local x y x2 y2 k; panel; free ''; saved_seg; ui find "Nu ai salvat nimic încă." --has >/dev/null; shot saved-empty; ui absent "Idei din lista mea"; ui find "Liste de încercat" --scroll >/dev/null; up; ui tap "Adaugă în listă" --last --scroll; kb; sleep 1; over=$(ui edit last --box); [ "${over##* }" -le "$(kb_top)" ]
  # unul după altul, fără să atingă iar câmpul
  for k in Solaris Amelie Casablanca; do adb shell input text $k; sleep 1; adb shell input keyevent 66; chk "s.tl[0].n==='$k' && s.tl[0].k==='film' && s.tl[0].dn===false"; kb_shown; done; adb shell input text Metropolis; sleep 1; shot lists-keyboard
  # ultimul, cu tasta de pe ecran
  k=$(ui find '^(Done|Gata|Enter|Terminat)$' --re --all --last --once 2>/dev/null || true); echo "tasta „Gata”: [$k]"; if [ -n "$k" ]; then adb shell input tap $k; else adb shell input keyevent 66; fi; chk 's.tl.map(x=>x.n).join()==="Metropolis,Casablanca,Amelie,Solaris"'; kb_shown
  hidekb; ui find "Filme 4" >/dev/null; ui find Solaris --scroll >/dev/null; up 1300; read -r x y < <(ui find Solaris); read -r x2 y2 < <(ui find Amelie)
  adb shell "input tap $x $y; sleep 0.35; input tap $x2 $y2"; chk 's.tl.filter(x=>x.dn).map(x=>x.n).join()==="Amelie,Solaris"'; ui find Solaris --checked >/dev/null; ui find Amelie --checked >/dev/null; if ui find Casablanca --checked --once 2>/dev/null; then echo "Casablanca e bifat"; false; fi; shot lists-ticked; chk '!s.ch'
  # propunerile din panou
  ui tap "Adaugă Arrival" --scroll; ui find "Adăugat la filme" >/dev/null; chk 's.tl[0].n==="Arrival" && s.tl.length===5'; gone "Adaugă Arrival"; ui find "Adaugă Dune" --scroll >/dev/null; shot lists-offers
  # ștergere și „Anulează”
  fresh; free_tab; saved_seg; ui tap "Șterge Casablanca" --scroll; undo lists-undo "Șters din listă"; chk 's.tl.map(x=>x.n).join()==="Arrival,Metropolis,Casablanca,Amelie,Solaris"'; fresh; chk 's.tl.length===5 && s.tl.filter(x=>x.dn).length===2'
  free_tab; saved_seg; ui tap Cărți --scroll; ui find "Nimic aici încă. Scrie ce vrei să încerci." --scroll >/dev/null
}
try lists "listele: mai multe adăugate la rând, bife repezi pe rânduri diferite, propunerile, „Anulează”"

challenge() {
  local p; p=$(date -d "$(date +%Y-%m-15) -1 month" +%Y-%m); panel
  free "s.ch={on:true,m:{'$p':{t:'Atelier de ceramica',d:'$p-10'}}};s.tl=[{id:'a1',k:'film',n:'Dune',dn:false},{id:'a2',k:'film',n:'Solaris',dn:false}]"
  ui find "Mergi o dată la patinoar luna asta." --has --scroll >/dev/null; ui find "Serie: 1 lună la rând." --has >/dev/null; ui find "încă nu" >/dev/null
  saved_seg; ui tap Dune --scroll; ui find "Bifat și pentru provocarea lunii" >/dev/null; adb exec-out screencap -p > challenge-from-list.png; chk "s.ch.m['$MONTH'].t==='Dune' && Object.keys(s.ch.m).length===2"
  sleep 4; ui tap Solaris --scroll; sleep 1; ui absent "Bifat și pentru provocarea lunii"; chk "s.tl.every(x=>x.dn) && s.ch.m['$MONTH'].t==='Dune' && Object.keys(s.ch.m).length===2" # luna se bifează o singură dată
  ui tap Dune --scroll; chk "!s.tl.find(x=>x.n==='Dune').dn && s.ch.m['$MONTH'].t==='Dune'"
  to_top; ui tap '^Idei$' --re; ui find "Ai făcut: Dune." --has --scroll >/dev/null; ui find "Serie: 2 luni la rând." --has >/dev/null; shot challenge-done
  # foaia, scrisă de mână; un text partajat între timp o așteaptă
  free 's.ch={on:true,m:{}}'; ui tap "Am făcut-o" --scroll; ui find "Ce ai făcut nou?" >/dev/null; ui tap "Bifează luna" --scroll; ui find "Scrie pe scurt ce ai făcut" >/dev/null; chk '!Object.keys(s.ch.m).length'; write 1 FaptaMea; over_kb FaptaMea; shot challenge-sheet-kb; hidekb
  adb shell "am start -a android.intent.action.SEND -t text/plain -p $W --es android.intent.extra.TEXT 'Programare la dentist'" >/dev/null; sleep 3; [ "$(ui edit 1 --text)" = FaptaMea ]; ui tap "Bifează luna" --scroll; chk "s.ch.m['$MONTH'].t==='FaptaMea'"; ui find "Programare la dentist" --has >/dev/null; shot challenge-then-shared; back
  # oprită, apoi pornită
  free ''; ui tap "Pornește: Provocare: ceva nou în fiecare lună" --scroll; ui find "Provocarea e pornită" >/dev/null; chk 's.ch.on===true'; ui tap "Oprește provocarea" --scroll; chk 's.ch.on===false'
}
try challenge "provocarea: un film bifat bifează și luna, o singură dată; foaia scrisă de mână"

# frames <nume>: câte cadre a desenat aplicația de la ultimul `reset` și cât de încet
reset_frames() { adb shell dumpsys gfxinfo $W reset >/dev/null; }
frames() { adb shell dumpsys gfxinfo $W | tr -d '\r' | grep -m6 -E '^(Total frames|Janky frames:|50th|90th|95th|99th)' | sed 's/^ *//' | paste -sd';' | sed "s/^/CADRE $1: /" | tee frames.tmp; [ "$(grep -oE 'rendered: [0-9]+' frames.tmp | grep -oE '[0-9]+')" -gt ${2:-10} ]; }
p50() { grep -oE '50th[^0-9]*[0-9]+' frames.tmp | grep -oE '[0-9]+$'; }
page_moves() { local i; reset_frames; for i in 1 2 3; do adb shell input swipe 540 1700 540 700 300; adb shell input swipe 540 700 540 1700 300; done; frames "$1"; }
# tick_time <rând> <nume>: cât trece de la atingere până bifa e pe disc
tick_time() { local x y t; read -r x y < <(ui find "$1" --scroll); reset_frames; t=$(date +%s%3N); adb shell input tap $x $y; while ! disk | grep -q "\"n\":\"$1\",\"dn\":true"; do if [ $(($(date +%s%3N) - t)) -gt 15000 ]; then echo "bifa nu a ajuns pe disc"; return 1; fi; done; TOOK=$(($(date +%s%3N) - t)); sleep 2; frames "bifa, $2" 0; echo "BIFĂ $2: $TOOK ms până pe disc"; }
big() {
  local small; panel
  free 's.saved=[{t:"IdeeVeche10",d:"Un text",c:"gratis",m:"",ts:1}];s.tl=Array.from({length:5},(_,i)=>({id:"l"+i,k:"film",n:"Film"+(100+i),dn:false}))'; saved_seg; ui find Film103 --scroll >/dev/null; page_moves "derulare, 1 idee și 5 rânduri"; small=$(p50); tick_time Film103 "5 rânduri"
  free "$SIXTY;s.tl=Array.from({length:300},(_,i)=>({id:'l'+i,k:'film',n:'Film'+(100+i),dn:false}))"; reset_frames; SECONDS0=$(date +%s%3N); saved_seg; echo "Deschiderea „Salvate” plină, cu căutarea ei pe ecran: $(($(date +%s%3N) - SECONDS0)) ms"; frames "deschidere, 60 de idei și 300 de rânduri" 0; shot big-saved; page_moves "derulare printre idei, 60 și 300"
  for i in $(seq 40); do if ui find '^Film10[0-9]$' --re --once >/dev/null 2>&1; then break; fi; adb shell input swipe 540 1700 540 500 250; sleep 1.5; done; page_moves "derulare printre rânduri, 60 și 300"; shot big-lists; echo "jumătate din cadre sub: $(p50) ms, față de $small ms cu lista mică"; [ "$(p50)" -le $((small * 3 + 50)) ]
  tick_time Film107 "60 de idei și 300 de rânduri"; [ $TOOK -lt 5000 ]; chk 's.tl.filter(x=>x.dn).length===1 && s.tl.length===300 && s.saved.length===60'
  # al 301-lea e refuzat, cu mesaj
  for i in $(seq 20); do if ui edit last --once >/dev/null 2>&1; then break; fi; adb shell input swipe 540 900 540 1600 400; sleep 1; done; kb; adb shell input text Unul; adb shell input keyevent 66; ui find "Lista e plină. Șterge ce ai încercat." >/dev/null; adb exec-out screencap -p > big-full.png; chk 's.tl.length===300 && !s.tl.some(x=>x.n==="Unul")'
}
try big "300 de rânduri într-o listă și 60 de idei: derularea și bifa, în cifre; al 301-lea e refuzat"

# travel <dată și oră UTC>: telefonul și serverul la ora asta, aplicația oprită
travel() { adb shell settings put global auto_time 0; adb shell cmd uimode night no; start; sleep 3; closed; clock "$(date -ud "$1" +%s)"; }
present() { stop_app; adb shell su 0 date -u "@$(date +%s)" >/dev/null; post _clock "{\"now\":$(date +%s)}"; adb shell settings put global auto_time 1; }
island_open() { ui tap "De rezolvat curând. Atinge pentru detalii"; ui find '^Minivacanță ' --re >/dev/null; }
weekend() {
  # 20 aprilie 2027: Paștele, liber de vineri, 30 aprilie, până luni, 3 mai
  local brk='{id:"r1",g:"auto",t:"rca",n:"Logan",d:"2027-04-30"},{id:"b1",g:"fac",t:"cur",n:"Enel",d:"2027-05-03"},{id:"s1",g:"sub",t:"sub",n:"Netflix",p:40,c:"m",d:"2027-05-01"}' per='{id:"p1",g:"per",t:"prog",n:"Dentist",d:"2027-05-03"}' br="vin., 30 apr. – lun., 3 mai"
  panel; travel "2027-04-20 12:00"; free "s.bud={inc:0,fun:300};s.items=[$brk,$per]"
  ui find "Weekendul tău, sâm., 24 apr. – dum., 25 apr." --scroll >/dev/null; ui find "Nu ai nimic în agendă în weekend." >/dev/null; ui find "Buget de ieșiri: cam 75 lei pe weekend." >/dev/null; up; ui find "$br: 4 zile libere" --has --scroll >/dev/null; ui find "În zilele libere ai: " --has --scroll --text | tee have.tmp; for t in "RCA · Logan (30 apr.)" "Netflix (1 mai)" "Curent · Enel (3 mai)"; do grep -qF "$t" have.tmp; done; if grep Dentist have.tmp; then echo "ce e personal nu e de rezolvat"; false; fi; shot weekend-break
  ui tap "Toate zilele libere" --scroll; ui find "Zile libere și minivacanțe" >/dev/null; ui find "$br 2027: 4 zile libere" --has >/dev/null; sleep 1; shot holidays; ui find "până la sfârșitul lui 2029" --has --scroll >/dev/null; back
  ui tap "Idei pentru minivacanță" --scroll; in_view "$HOME_TITLE"; to_top; ui find "$DET" --scroll >/dev/null; ui edit last --text --once | tee det.tmp; grep -qF "Avem 4 zile libere, $br. Vrem o mică vacanță sau ieșiri." det.tmp; hidekb
  # Agenda: nimic urgent, deci cardul
  ui tap "Agendă" --last; ui find "Minivacanță: $br" --has --scroll >/dev/null; ui find "Rezolvă înainte, ca să ai pauza liberă." --has >/dev/null; shot break-agenda
  # cu ceva urgent, linia trece în insulă, cu două termene și „încă 1”
  free "s.items=[$brk,{id:\"c1\",g:\"auto\",t:\"itp\",n:\"Logan\",d:\"2027-04-24\"}]"; ui find "Ai deja în agendă: sâmbătă: ITP · Logan." --scroll >/dev/null; to_top; ui tap "Agendă" --last; ui find "Adaugă un termen" >/dev/null; ui absent "Minivacanță" --has; island_open; ui find '^Minivacanță ' --re --text | tee line.tmp; grep -qE "^Minivacanță $br: ai .*\(30 apr\.\).* și încă 1\. Rezolvă înainte\.$" line.tmp; shot break-island
  # fără nimic de rezolvat în pauză: nici card, nici linie
  seed "s.items=[$per]"; ui find Dentist >/dev/null; sleep 2; ui absent "Minivacanță" --has
}
try weekend "cu data înainte de Paște: weekendul, minivacanța, foaia zilelor libere, cardul din Agendă și linia din insulă"
present

CONT="{onb:true,at:Date.now(),nt:{d:7,h:'09:00',ask:'x'},items:[],saved:[{t:'IdeeCont1',d:'din cont',c:'gratis',m:'',ts:2},{t:'IdeeComuna',d:'din cont',c:'',m:'',ts:1}],tl:[{id:'c1',k:'film',n:'FilmCont',dn:false},{id:'x1',k:'film',n:'ComunCont',dn:false}],ch:{on:true,m:{'2026-10':{t:'DinCont',d:'2026-10-05'}}}}"
# server '<expresie JS care schimbă c>': rândul Anei pe server, cu ce are în cont
server() { node -e "const c=$CONT;$1;console.log(JSON.stringify({rev:80,refresh:'rt-proba-5a',state:c}))" > row.tmp; curl -sf -X POST $FAKE/_seed -d @row.tmp >/dev/null; rm row.tmp; }
new_phone() { stop_app; adb shell pm clear $W; adb shell cmd locale set-app-locales $W --locales ro-RO; }
sign_in() { ui find 'Adaugă (un termen|primul tău termen)' --re >/dev/null; ui tap "Mai mult" --last; ui tap "Creează un cont sau conectează-te" --has --scroll; login ana@test.ro; chk 's.acct?.e==="ana@test.ro"'; }
both_have() { chk "$1"; rchk "$1"; fresh; ui find "Adaugă un termen" --has >/dev/null; sleep 6; chk "$1"; rchk "$1"; } # pe telefon și în cont, și după repornire
shows() { local t; free_tab; ui find "Salvate $1" >/dev/null; saved_seg; for t in "${@:2}"; do ui find "^$t" --re --scroll >/dev/null; done; }
names="const n=k=>(s[k]||[]).map(x=>k==='tl'?x.n:x.t).sort().join()"
join_both() {
  panel; new_phone; account u-ana ana@test.ro; server "c.items=[{id:'q1',g:'per',t:'prog',n:'DinCont',d:'$(D 9)'}]"
  seed "s.saved=[{t:'IdeeTelefon1',d:'din telefon',c:'',m:'',ts:4},{t:'IdeeComuna',d:'din telefon',c:'',m:'',ts:3}];s.tl=[{id:'t1',k:'film',n:'FilmTelefon',dn:true},{id:'x1',k:'film',n:'ComunTelefon',dn:false}];s.ch={on:false,m:{'2026-11':{t:'DinTelefon',d:'2026-11-05'}}};s.cars=[{id:'k1',n:'Logan'}]"
  sign_in; all="(()=>{$names;return s.items.length===1&&s.items[0].n==='DinCont'&&n('saved')==='IdeeComuna,IdeeCont1,IdeeTelefon1'&&s.saved.find(x=>x.t==='IdeeComuna').d==='din cont'&&n('tl')==='ComunCont,FilmCont,FilmTelefon'&&s.tl.find(x=>x.id==='t1').dn&&s.ch.on===true&&s.ch.m['2026-10'].t==='DinCont'&&s.ch.m['2026-11'].t==='DinTelefon'&&s.cars.length===1})()"
  both_have "$all"; shows 3 IdeeCont1 IdeeTelefon1 FilmCont FilmTelefon; shot join-phone
  # telefon nou, gol: primește tot, iar contul rămâne întreg
  new_phone; start; ui find "Adaugă primul tău termen" >/dev/null; free_tab; ui find '^Salvate$' --re >/dev/null; ui tap "Agendă" --last; sign_in; both_have "$all"; shows 3 IdeeCont1 IdeeTelefon1 FilmCont FilmTelefon; shot join-new-phone
}
try join_both "conectarea: telefon cu idei fără termene și cont cu agendă și idei; apoi un telefon nou, gol"
join_ideas() {
  panel; new_phone; account u-ana ana@test.ro; server ''; start; sign_in
  all="(()=>{$names;return n('saved')==='IdeeComuna,IdeeCont1'&&n('tl')==='ComunCont,FilmCont'&&s.ch.on===true&&s.ch.m['2026-10'].t==='DinCont'})()"; both_have "$all"; shows 2 IdeeCont1 IdeeComuna FilmCont
  # telefonul deconectat, cu schimbări, la un cont fără termene: la același rând rămâne ce s-a schimbat pe telefon
  new_phone; account u-ana ana@test.ro; server ''; seed "s.saved=[{t:'IdeeTelefon1',d:'din telefon',c:'',m:'',ts:4}];s.tl=[{id:'x1',k:'film',n:'ComunTelefon',dn:true}]"; sign_in
  all="(()=>{$names;return n('saved')==='IdeeComuna,IdeeCont1,IdeeTelefon1'&&n('tl')==='ComunTelefon,FilmCont'&&s.tl.find(x=>x.id==='x1').dn&&s.ch.m['2026-10'].t==='DinCont'})()"; both_have "$all"; shows 3 IdeeTelefon1 IdeeCont1 ComunTelefon
}
try join_ideas "conectarea la un cont cu idei, dar fără termene: un telefon gol nu șterge nimic, unul cu schimbări le păstrează"

# hides <nume> <captura cu ce nu are voie să se vadă>: ieșire și întoarcere cu PIN: nici filmul, nici Recentele nu o arată
hides() { home; snap $1-recents; px blank $1-recents.png; film $1 start; pad; covered; shot $1-pad; px hidden $2 $1.mp4 10 $1-pad.png; px hidden $2 $1-recents.png 10; }
pin_results() {
  local t; panel; free ''; details DetaliuProbei; kb_tap "Dă-mi idei"; in_view "$HOME_TITLE"; next_card; t=$(name "$(ui front "$IDEA")"); shot pin-open
  home; snap pin-open-recents; film pin-open start; px seen pin-open.png pin-open-recents.png; px seen pin-open.png pin-open.mp4 # fără PIN se văd amândouă: verificările de mai jos au ce prinde
  more; new_pin; free_tab; ui find "Nu e ce cauți?" --scroll >/dev/null; [ "$(name "$(ui front "$IDEA")")" = "$t" ]; sleep 4; shot pin-results; hides pin-over-results pin-results.png
  pin 1234; gone "Introdu PIN-ul"; [ "$(name "$(ui front "$IDEA")")" = "$t" ]; to_top; ui find "$DET" --scroll >/dev/null; [ "$(ui edit last --text --once)" = DetaliuProbei ]; hidekb; closed; start; unlock; free_tab; ui absent "$IDEA" --re
}
try pin_results "PIN peste rezultate: nimic în film, în Recente sau pe ecran înainte de el, apoi același cartonaș"
pin_sheet() {
  panel; free 's.ch={on:true,m:{}};s.saved=[{t:"IdeeVeche10",d:"Un text",c:"",m:"",ts:1}]'; more; new_pin; free_tab; ui tap "Am făcut-o" --scroll; ui find "Ce ai făcut nou?" >/dev/null; write 1 FaptaMea; hidekb; sleep 1; shot pin-sheet; hides pin-over-sheet pin-sheet.png
  chk '!Object.keys(s.ch.m).length'; pin 1234; gone "Introdu PIN-ul"; ui find "Ce ai făcut nou?" >/dev/null; [ "$(ui edit 1 --text)" = FaptaMea ]; hidekb; ui tap "Bifează luna" --scroll; chk "s.ch.m['$MONTH'].t==='FaptaMea'"
}
try pin_sheet "PIN peste foaia provocării: nimic la vedere, apoi textul scris e la locul lui"

# packets: câte pachete a trimis aplicația, oriunde, socotite de nucleu după uid
packets() { local t n=0; for t in iptables ip6tables; do t=$(adb shell su 0 $t -nvxL OUTPUT 1 | tr -d '\r' | awk '{print $1}'); [[ $t =~ ^[0-9]+$ ]]; n=$((n + t)); done; echo $n; }
count_on() { uid=$(adb shell pm list packages -U $W | tr -d '\r' | sed 's/.*uid://'); local t; for t in iptables ip6tables; do adb shell su 0 $t -I OUTPUT 1 -m owner --uid-owner $uid; done; }
count_off() { local t; for t in iptables ip6tables; do adb shell su 0 $t -D OUTPUT 1 || true; done; }
settled() { local a b i; a="$(packets) $(log_size)"; for i in 1 2 3 4 5 6; do sleep 12; b="$(packets) $(log_size)"; if [ "$a" = "$b" ]; then echo "liniște: $a pachete și cereri"; return 0; fi; a=$b; done; echo "aplicația trimite mereu ceva"; return 1; }
seen() { curl -sf -X POST $FAKE/_seen -d "{\"text\":\"$1\"}" | node -e 'console.log(JSON.parse(require("fs").readFileSync(0,"utf8")).n)'; }
quiet() {
  local p l t; panel; new_phone; account u-ana ana@test.ro; server "c.items=[{id:'q1',g:'per',t:'prog',n:'DinCont',d:'$(D 9)'}]"; start; sign_in; fresh; count_on; ui find "Adaugă un termen" --has >/dev/null; free_tab; settled; p=$(packets); l=$(log_size)
  details DetaliuProbei; kb_tap "Dă-mi idei"; in_view "$HOME_TITLE"; to_top; ui tap "Dă-mi idei" --scroll; in_view "$HOME_TITLE"; ui tap "Mai ieftin" --scroll; in_view "$HOME_TITLE"; to_top; ui tap "Surprinde-mă" --scroll; ui tap "Idei pentru weekend" --scroll; sleep 8
  echo "După cinci întrebări: $(packets) pachete (înainte $p), $(log_size) cereri (înainte $l)"; [ "$(packets)" = $p ]; [ "$(log_size)" = $l ]
  # și verificarea prinde o cerere: o idee salvată pleacă în cont, tot fără ce e scris în „Detalii”
  t=$(ui front "$IDEA" --scroll | grep -oE 'Idee[A-Z][a-z]+[0-9]+'); ui tap "Salvează: $t" --scroll; rchk "s.saved.some(x=>x.t==='$t')"; [ "$(packets)" -gt $p ]; [ "$(log_size)" -gt $l ]; echo "Ideea salvată: $(packets) pachete, $(log_size) cereri; în cereri „$t” de $(seen $t) ori, „DetaliuProbei” de $(seen DetaliuProbei) ori"
  [ "$(seen $t)" -gt 0 ]; [ "$(seen DetaliuProbei)" = 0 ]
}
try quiet "cu contul conectat, nicio cerere și niciun pachet la cele cinci feluri de a cere idei; o idee salvată se vede în numărătoare"
count_off

traces() {
  local t; panel; adb shell log -t LaTimpProba timp-liber-start; free 's.ch={on:true,m:{}}'; details DetaliuProbei; kb_tap "Dă-mi idei"; in_view "$HOME_TITLE"; t=$(name "$(ui front "$IDEA")"); ui tap "Salvează: $t"; chk 's.saved.length===1'
  ui tap "Am făcut-o" --scroll; write 1 FaptaMea; hidekb; ui tap "Bifează luna" --scroll; chk "s.ch.m['$MONTH'].t==='FaptaMea'"; saved_seg; ui tap "Adaugă în listă" --last --scroll; kb; adb shell input text FilmulMeu; adb shell input keyevent 66; chk 's.tl[0].n==="FilmulMeu"'; hidekb; ui tap "Șterge: $t" --scroll; chk '!s.saved.length'
  adb shell run-as $W log -t LaTimpProba "ControlJurnal DetaliuProbei" # un rând scris chiar sub numele aplicației: căutarea trebuie să-l găsească, și doar pe el
  uid=$(adb shell pm list packages -U $W | tr -d '\r' | sed 's/.*uid://'); adb logcat -d > log.tmp; grep -q timp-liber-start log.tmp; adb logcat -d -b main,system,crash --uid $uid > log.tmp; echo "Rânduri ale aplicației (uid $uid) în jurnal: $(wc -l < log.tmp)"; [ "$(wc -l < log.tmp)" -gt 20 ]
  grep -iE 'DetaliuProbei|Idee(Acasa|Afara|Cineva|Mine|Veche|Cont|Comuna|Telefon)|FaptaMea|Fapta|FilmulMeu|Film(Cont|Telefon|1[0-9][0-9])|Solaris|Patinoar|Cort din' log.tmp | tee found.tmp; rm log.tmp; [ "$(grep -c ControlJurnal found.tmp)" = 1 ]; [ "$(wc -l < found.tmp)" = 1 ]
}
try traces "nimic din „Timp liber” în jurnalul aplicației; un rând pus anume se găsește"

# Capturile, cu data, agenda și panoul din android/docs/ref/5a (2 ianuarie 2027)
FULL='s.saved=[{t:"Puzzle sau joc de societate",d:"Alegeți unul pentru 60 de minute, fără telefon.",c:"gratis",m:"",ts:2},{t:"Drumeție de o zi",d:"Un traseu marcat, ușor, la cel mult două ore de casă.",c:"~60 lei",m:"traseu marcat",ts:1}];s.tl=[{id:"a1",k:"film",n:"Dune",dn:false},{id:"a2",k:"film",n:"Interstellar",dn:true},{id:"a3",k:"rest",n:"Trattoria de la colț",dn:false}];s.cars=[{id:"c1",n:"B 12 ABC"}];s.items=[{id:"i1",g:"fac",t:"cur",n:"Enel",d:"2027-01-06",p:120},{id:"i2",g:"auto",t:"rca",n:"B 12 ABC",d:"2027-01-02",car:"c1"}];s.ch={on:true,m:{"2026-12":{t:"Atelier de ceramică",d:"2026-12-10"}}};s.bud={inc:0,fun:300}'
OWN='^(Cort din|Atelier de pizza|Seară de jocuri de)'
sed "s/$MONTH/2027-01/" panel-lists.json > panel-look.json
looks() {
  travel "2027-01-02 12:00"; panel panel-look.json
  free ''; sleep 1; look look-ideas "Idei și planuri"; ui tap Ajustează --scroll; sleep 1; look look-adjust "Cu cine"; ui tap "Dă-mi idei" --scroll; in_view "$HOME_TITLE" "$OWN"; look look-results "$HOME_TITLE"
  ui tap "Timp liber" --last; sleep 1; look look-menu "Timp liber"; back; ui tap "Pune în agendă: Cort din pături în sufragerie" --scroll; ui find "Termen nou" >/dev/null; sleep 1; shot look-form; back; ui find "Provocare: ceva nou în fiecare lună" --scroll >/dev/null; up; look look-challenge-off "Provocare: ceva nou în fiecare lună"
  saved_seg; look look-saved-empty "Liste de încercat"; free "$FULL"; ui find "Weekendul tău, sâm., 2 ian. – dum., 3 ian." --scroll >/dev/null; up 1100; look look-weekend "Minivacanță: Boboteaza, Sfântul Ioan"; ui find "Oprește provocarea" --scroll >/dev/null; up; look look-challenge "Oprește provocarea"
  ui tap "Am făcut-o" --scroll; ui find "Ce ai făcut nou?" >/dev/null; sleep 1; look look-challenge-sheet "Ce ai făcut nou?"; back; ui tap "Toate zilele libere" --once 2>/dev/null || { adb shell input swipe 540 900 540 1700 400; ui tap "Toate zilele libere"; }; sleep 1; look look-holidays "Zile libere și minivacanțe"; back
  saved_seg; look look-saved "Colecția ta"; ui find "Liste de încercat" --scroll >/dev/null; up; look look-lists "Liste de încercat"; ui tap "Agendă" --last; sleep 1; island_open; look look-break-island "De rezolvat curând"
  # din mijlocul „Ideilor”, meniul barei deschide „Salvate” de sus
  fresh; free_tab; up; up; ui absent "Idei și planuri"; ui tap "Timp liber" --last; ui tap "Salvate 2" --last; ui find "Idei și planuri" >/dev/null; ui find "Colecția ta" --has >/dev/null
}
try looks "capturile, zi și noapte, ca în referință; meniul barei deschide „Salvate” de sus"
looks_en() {
  travel "2027-01-02 12:00"; panel panel-look.json; adb shell cmd locale set-app-locales $W --locales en-US; seed "$FULL"; ui find "Add a due date" >/dev/null; sleep 2; ui tap "Free time" --last; ui find "Ideas and plans" >/dev/null; shot en-ideas; ui tap "Give me ideas" --scroll; ui find "^Ideas · " --re >/dev/null; sleep 1; shot en-results
  ui find '^Your weekend, ' --re --scroll >/dev/null; up 1100; shot en-weekend; ui tap "All days off" --scroll; sleep 1; shot en-holidays; ui absent 'Boboteaza|zile|liber' --re; back; ui tap "I did it" --scroll; sleep 1; shot en-challenge-sheet; back; to_top; ui tap '^Saved' --re; sleep 1; shot en-saved; ui find "Lists to try" --scroll >/dev/null; up; shot en-lists
}
english_end() { adb shell cmd locale set-app-locales $W --locales ro-RO; sleep 2; }
try looks_en "în engleză"
english_end

# tight <nume>: aceleași ecrane, strâmte; drumul până la capăt dovedește că butoanele se pot atinge
tight() {
  travel "2027-01-02 12:00"; panel panel-look.json; free "$FULL"; shot $1-ideas; ui tap "Dă-mi idei" --scroll; sleep 2; ui find "$HOME_TITLE" >/dev/null; shot $1-results; ui tap "Salvează: Cort din pături în sufragerie" --scroll; chk 's.saved.length===3'; sleep 1; shot $1-card; ui find "Vreme rea" --scroll >/dev/null; shot $1-refine
  ui find '^Weekendul tău' --re --scroll >/dev/null; up 1100; shot $1-weekend; ui tap "Toate zilele libere" --scroll; ui find "Zile libere și minivacanțe" >/dev/null; sleep 1; shot $1-holidays; back; ui find "Oprește provocarea" --scroll >/dev/null; shot $1-challenge; ui tap "Am făcut-o" --scroll; ui find "Ce ai făcut nou?" >/dev/null; sleep 1; shot $1-challenge-sheet; write 1 FaptaMea; hidekb; ui tap "Bifează luna" --scroll; chk 's.ch.m["2027-01"].t==="FaptaMea"'
  saved_seg; shot $1-saved; ui tap "Adaugă în listă" --last --scroll; kb; adb shell input text Solaris; hidekb; sleep 1; ui tap '^Adaugă$' --re --scroll; chk 's.tl[0].n==="Solaris"'; ui tap Solaris --scroll --last; chk 's.tl[0].dn===true'; shot $1-lists; ui find "Adaugă Arrival" --scroll >/dev/null; shot $1-offers
  ui tap "Agendă" --last; sleep 1; island_open; sleep 1; shot $1-island
}
narrow() { sized 540 1.0 tight narrow; }
try narrow "la 320 dp"
large() { sized reset 2.0 tight large; }
try large "cu cel mai mare text al telefonului"
both() { sized 540 2.0 tight both; }
try both "la 320 dp cu cel mai mare text"
plain; present

no_crash() { gate; }
try no_crash "fără ANR sau crash până aici"

upgrade() {
  adb uninstall $W; old_app; adb logcat -c; log_mark
  # două idei, două filme și luna, puse chiar de funcțiile aplicației vechi
  node android/tools/webview.mjs 9222 "(async()=>{const w=f=>new Promise((ok,no)=>{let i=0;const t=setInterval(()=>{if(f()){clearInterval(t);ok()}else if(++i>60){clearInterval(t);no(new Error('prea mult: '+f))}},500)});await w(()=>typeof S!=='undefined'&&S.items&&S.items.length);tab('free');for(const c of ['out','me']){setCat(c);askIdeas();await w(()=>!BUSY&&IDEAS.length);saveIdea(0)}FSEG='saved';render();for(const n of ['Dune','Solaris']){TLF='film';render();document.getElementById('tl_n').value=n;tlAdd()}tlDone(S.tl.find(x=>x.n==='Dune').id);chSet(true);chDone();document.getElementById('ch_t').value='Atelier de ceramica';chSave();await new Promise(r=>setTimeout(r,1000));return localStorage.getItem('buzunar.v2')})()" > old.tmp
  node -e 'const s=JSON.parse(require("fs").readFileSync("old.tmp","utf8"));console.log(JSON.stringify([s.saved,s.tl,s.ch]));process.exit(s.saved.length===2&&s.tl.length===2&&s.tl.filter(x=>x.dn).length===1&&Object.keys(s.ch.m).length===1?0:1)'
  sleep 3; adb exec-out screencap -p > upgrade-old.png; closed; adb forward --remove tcp:9222; is_offline
  adb install -r "$kotlin_apk"; online; adb shell cmd locale set-app-locales $W --locales ro-RO; start; free_tab; ui find "Salvate 2" >/dev/null
  same="(o=>JSON.stringify([s.saved,s.tl,s.ch])===JSON.stringify([o.saved,o.tl,o.ch]))(JSON.parse(require('fs').readFileSync('old.tmp','utf8')))"; chk "$same"
  ui find "Ai făcut: Atelier de ceramica." --has --scroll >/dev/null; shot upgrade-challenge; saved_seg; for t in $(node -e 'console.log(JSON.parse(require("fs").readFileSync("old.tmp","utf8")).saved.map(x=>x.t.replace(/\s/g,"_")).join("\n"))'); do ui find "${t//_/ }" --has --scroll >/dev/null; done; shot upgrade-saved
  ui find Solaris --scroll >/dev/null; up; ui find Dune --checked --scroll >/dev/null; if ui find Solaris --checked --once 2>/dev/null; then echo "Solaris e bifat"; false; fi; shot upgrade-lists; fresh; ui find "Agendă" --last >/dev/null; sleep 2; chk "$same"; rm old.tmp; gate
}
try upgrade "peste aplicația veche: ideile salvate, lista și luna bifată apar neschimbate"
verdict
