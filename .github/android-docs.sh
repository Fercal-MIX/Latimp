#!/bin/bash
# Proba 4c pe emulator: „Adaugă rapid din text” și documentele atașate, alese cu selectorul sistemului și deschise în browser. Serverul e cel fals; `_files` arată ce e în coșul lui.
# Pornește de la o instalare curată. Pașii sunt independenți: fiecare își scrie agenda (`seed` fără cont, `signed` cu contul Anei), iar unul picat își lasă diagnosticul (fail-<pas>*).
set -eE
. .github/android-common.sh
SECRET='Dentist|TextulMeu|Logan|polita|poza|Document|Alege un fișier|^Agend'
A=u-ana; H1=$(printf 'a1%.0s' {1..16}) H2=$(printf 'b2%.0s' {1..16}) H3=$(printf 'c3%.0s' {1..16})
DEN="{id:'p11',g:'per',t:'prog',n:'Dentist',d:d(12),rep:0,note:''" # rămâne deschis, pentru `att`
VAC="{id:'p12',g:'per',t:'prog',n:'Vaccin',d:d(20),rep:0,note:''"
DOCS="att:[{id:'$H1',n:'polita.pdf',t:'pdf'},{id:'$H2',n:'poza.jpg',t:'img'}]"
post() { curl -sf -X POST $FAKE/$1 -d "$2" >/dev/null; }
account() { post _user "{\"id\":\"$1\",\"email\":\"$2\"}"; }
put_file() { post _files "{\"name\":\"$1\",\"type\":\"application/pdf\",\"text\":\"%PDF-1.4 proba\"}"; }
# login <adresa>: din foaia contului deschisă până la sfârșitul conectării
login() {
  write 1 $1; hidekb; if ! ui find "Am cel puțin 16 ani" --has --checked --once >/dev/null 2>&1; then ui tap "Am cel puțin 16 ani" --has --scroll; fi; ui tap "Trimite e-mailul" --scroll
  ui find "Verifică e-mailul" >/dev/null; write 1 12345678; hidekb; ui tap "Conectează-te" --scroll
}
empty_phone() { stop_app; adb shell pm clear $W; adb shell cmd locale set-app-locales $W --locales ro-RO; account $A ana@test.ro; post _files '{"clear":true}'; }
# signed '<expresie JS care pune s.items…>' [fișier…]: agenda asta, pe telefon și în contul Anei, conectat, fără PIN; fișierele sunt deja pe server, în dosarul ei
signed() {
  local want f; stop_app; adb shell run-as $W rm -f files/lock.json files/lock-tries.json
  if ! disk 2>/dev/null | node -e "$js" 's.acct&&s.acct.e==="ana@test.ro"' 2>/dev/null; then
    empty_phone; start; ui find "Adaugă un termen" >/dev/null; ui tap "Mai mult" --last; ui tap "Creează un cont sau conectează-te" --has --scroll; login ana@test.ro
    chk 's.acct?.e==="ana@test.ro"'
  fi
  post _files '{"clear":true}'; for f in "${@:2}"; do put_file $A/$f; done
  put "s.items=[];s.cars=[];s.onb=true;s.nl=Date.now();s.prof={hide:true};s.nt.ask='x';$1"; want=$(disk | node -e 'console.log(JSON.stringify(JSON.parse(require("fs").readFileSync(0,"utf8")).items.map(x=>[x.id,x.att??null])))')
  start; ui find "Adaugă un termen" >/dev/null; rchk "JSON.stringify(s.items.map(x=>[x.id,x.att??null]))===$(node -e 'console.log(JSON.stringify(process.argv[1]))' "$want")"
}
# form <titlu>: foaia „Editează”; docs_of: derulată la documente, aproape de capătul ei
form() { ui more "$1" --last; ui tap "Editează"; ui find "Nume sau titlu" >/dev/null; }
down() { for i in 1 2 3 4; do adb shell input swipe 540 1700 540 500 200; done; sleep 1; }
new_form() { ui tap "Adaugă un termen"; ui tap Altceva --last; ui find "Termen nou" >/dev/null; sleep 2; }
# read_text <text>: scris și „Completează”; câmpul dispare și își închide singur tastatura: un Înapoi trimis prea devreme ar închide foaia
read_text() { write 1 "$1"; if [ -n "${2:-}" ]; then over_kb "$1" "Completează"; shot $2; fi; ui tap "Completează"; sleep 3; hidekb; ui find "Completat din text" --has >/dev/null; }
docs_of() { form "$1"; down; ui find "Documente atașate" --scroll >/dev/null; }
press_save() { down; ui tap "Salvează" --scroll; }
save() { press_save; gone "Editează"; }
in_picker() { for i in $(seq 15); do if front | grep -q documentsui; then sleep 2; return 0; fi; sleep 1; done; echo "selectorul sistemului nu e în față: $(front)"; return 1; }
in_app() { for i in $(seq 15); do if front | grep -q $W; then return 0; fi; sleep 1; done; echo "LaTimp nu e în față: $(front)"; return 1; }
# reach <fișier>: se vede în selector; din dosarul Download, dacă nu e printre cele recente
reach() { in_picker; if ! ui find "$1" --once >/dev/null 2>&1; then ui tap "Show roots"; sleep 1; ui tap '^Downloads?$' --re --last; sleep 2; fi; ui find "$1" --scroll >/dev/null; }
choose() { reach "$1"; ui tap "$1" --last; in_app; }
add_file() { ui tap "Alege un fișier" --scroll; choose "$1"; }
files_are() { json _files "JSON.stringify(x.map(f=>f.name).sort())===JSON.stringify($1.sort())"; } # așteaptă cel mult 30 s
still() { local got; got=$(curl -sf $FAKE/_files | node -e 'console.log(JSON.parse(require("fs").readFileSync(0,"utf8")).map(f=>f.name.split("/")[1]).sort().join(" "))') || return 1; if [ "$got" != "$*" ]; then echo "pe server așteptam acum [$*], sunt [$got]"; return 1; fi; }
until_s() { while [ $SECONDS -lt $1 ]; do sleep 1; done; }
# del <titlu>: „Șterge”, de două ori; T0 = secunda ultimei apăsări
del() { form "$1"; down; ui tap "Șterge" --scroll; sleep 1; ui tap "Apasă din nou ca să ștergi" --scroll; T0=$SECONDS; }
undo() { local x y; read -r x y < <(ui find "Anulează"); if [ -n "${1:-}" ]; then adb exec-out screencap -p > $1.png; fi; adb shell input tap $x $y; echo "„Anulează” după $((SECONDS - T0)) s"; }
erased="x=>x.m==='DELETE'&&x.p==='/storage/v1/object/attachments'&&x.s===200"
at_id() { disk | node -e 'console.log(JSON.parse(require("fs").readFileSync(0,"utf8")).items.find(x=>x.n===process.argv[1]).att[process.argv[2]].id)' "$1" $2; }

FAIL=fail-pregatire; step "Instalare curată; fișierele probei, puse în Download"
calm; adb install "$kotlin_apk"; adb shell cmd locale set-app-locales $W --locales ro-RO
# poza: drept, 2400 × 3200: roșu sus, verde stânga jos, albastru dreapta jos; în fișier stă culcată, cu orientarea 6 și cu locul
ffmpeg -v error -y -f lavfi -i "color=red:s=2400x3200,format=rgb24,drawbox=0:1200:1200:2000:lime:fill,drawbox=1200:1200:1200:2000:blue:fill,transpose=2" -frames:v 1 -pix_fmt yuvj444p poza.jpg
exiftool -q -overwrite_original -n -Orientation=6 -GPSLatitude=44.4268 -GPSLatitudeRef=N -GPSLongitude=26.1025 -GPSLongitudeRef=E -Make=AparatulProbei -DateTimeOriginal='2026:05:05 10:00:00' -XMP:City=OrasulProbei poza.jpg
private_tags() { exiftool -a -G1 -s "$1" | grep -iE '^\[(IFD|ExifIFD|GPS|XMP|IPTC|Photoshop|MakerNotes)|GPS'; }
private_tags poza.jpg; [ "$(private_tags poza.jpg | grep -c GPS)" -gt 3 ]; exiftool -s3 -ImageSize poza.jpg | grep -qx 3200x2400
{ printf '%%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 300 200]/Contents 4 0 R/Resources<</Font<</F1 5 0 R>>>>>>endobj\n4 0 obj<</Length 47>>stream\nBT /F1 24 Tf 30 100 Td (Polita probei RCA) Tj ET\nendstream endobj\n5 0 obj<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>endobj\ntrailer<</Root 1 0 R>>\n%%%%EOF\n'; } > polita.pdf
{ cat polita.pdf; head -c 5000001 /dev/zero; } > mare.pdf; echo "nu sunt un PDF" > fals.pdf; cp fals.pdf notite.txt
LUNG="Polita de asigurare RCA Logan 2027 semnata si stampilata.pdf"; cp polita.pdf "$LUNG"
for f in polita.pdf poza.jpg mare.pdf fals.pdf notite.txt "$LUNG"; do adb push "$f" "/sdcard/Download/$f" >/dev/null; done
adb shell content call --uri content://media --method scan_volume --arg external_primary; adb shell content query --uri content://media/external/downloads --projection _display_name:mime_type
# browserul telefonului, fără ecranele lui de bun venit
browser=$(adb shell cmd package resolve-activity --brief -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d http://example.com | tail -1 | tr -d '\r'); echo "Android $(adb shell getprop ro.build.version.sdk), browser: $browser"; [[ $browser == com.android.chrome/* ]]
adb shell log -t LaTimpProba documente-start; adb shell 'echo "chrome --disable-fre --no-default-browser-check --no-first-run" > /data/local/tmp/chrome-command-line'; adb shell am set-debug-app --persistent com.android.chrome

quick() {
  local due y; y=$(date +%Y); if [ "$(date +%m%d)" -gt 0312 ]; then y=$((y + 1)); fi; due=$y-03-12
  seed ''; ui find "Adaugă primul tău termen" >/dev/null; new_form; look quick-empty "Termen nou"
  ui tap "Completează"; ui find "Scrie ce vrei să adaugi" >/dev/null
  read_text "RCA 12 martie 450 lei" quick-typed; ui absent "Completează"; ui find "$due" --scroll >/dev/null; nothing_saved; sleep 1; look quick-filled "Completat din text"
  ui find 450 --scroll >/dev/null; nothing_saved; shot quick-filled-2
  fresh; ui find "Adaugă primul tău termen" >/dev/null; nothing_saved # ieșirea fără „Salvează” nu lasă nimic
  new_form; read_text "RCA Logan 12 martie 450 lei"; ui find Logan >/dev/null; nothing_saved; press_save
  one="s.items.length===1 && s.items[0].g==='auto' && s.items[0].t==='rca' && s.items[0].n==='Logan' && s.items[0].d==='$due' && s.items[0].p===450 && s.items[0].rep===12 && !('fromText' in s.items[0]) && s.cars.length===1 && s.cars[0].n==='Logan' && s.items[0].car===s.cars[0].id"
  chk "$one"; ui card "RCA · Logan" Auto --scroll >/dev/null; fresh; ui card "RCA · Logan" Auto --scroll >/dev/null; chk "$one"; sleep 1; shot quick-saved
}
try quick "„RCA 12 martie 450 lei” completează formularul; pe disc abia după „Salvează”, un termen și o mașină, și după repornire"

texts() {
  # două mașini rămân două: nimic din ce nu s-a înțeles nu devine mașină
  take_text() { new_form; read_text "$1"; press_save; gone "Termen nou"; }
  seed 's.cars=[{id:"k1",n:"Logan"},{id:"k2",n:"Duster"}];s.items=[{id:"p11",g:"per",t:"prog",n:"Dentist",d:d(12)}]'; ui find Dentist >/dev/null
  take_text "Rovinieta 12 martie 250 lei"; take_text "RCA pe 12 martie 1 500 lei"; take_text "RCA 12 martie 2000 euro"
  chk 's.cars.map(c=>c.n).join()==="Logan,Duster" && s.items.length===4 && s.items.slice(1).every(x=>["k1","k2"].includes(x.car) && x.d.endsWith("-03-12")) && s.items.slice(1).map(x=>x.t+":"+x.p).join()==="rov:250,rca:1500,rca:null" && /2000 euro/i.test(s.items[3].note) && !s.items[1].note && !s.items[2].note'
  # rândul scris și necitit: „Salvează” întâi completează, apoi salvează
  seed ''; new_form; write 1 "RCA Logan 12 martie 450 lei"; hidekb; press_save; from_top; nothing_saved; shot save-reads-line; press_save; chk 's.items.length===1 && s.items[0].t==="rca" && s.items[0].n==="Logan" && s.items[0].p===450 && s.cars.length===1'
  # dar nu schimbă ce a fost completat cu mâna: rândul trece în notă
  seed ''; new_form; write 1 "RCA 12 martie 450 lei"; hidekb; ui tap Netflix; up 800; write 2 40; hidekb; press_save; chk 's.items.length===1 && s.items[0].g==="sub" && s.items[0].n==="Netflix" && s.items[0].p===40 && s.items[0].note==="RCA 12 martie 450 lei" && !(s.cars||[]).length'
}
# from_top: completat și arătat de sus, fără nicio derulare
from_top() { local b; sleep 2; b=$(ui find "Completat din text" --box); echo "„Completat din text”: $b"; [ "${b##* }" -lt 2250 ]; ui find "Termen nou" >/dev/null; }
try texts "din text: două mașini rămân două; „Salvează” citește rândul scris, fără să strice ce e completat cu mâna"

# strip <nume> <zi|noapte>: derulată puțin câte puțin, pagina nu se vede sub ceas; între ceas și pictograme rămâne o singură culoare
strip() {
  local i; adb exec-out screencap -p > strip-0.png
  for i in 1 2 3 4; do adb shell input swipe 540 1500 540 1150 400; sleep 1; adb exec-out screencap -p > strip-$1-$i.png; px flat strip-$1-$i.png 300 0 500 124; done
  echo "Înainte și după derulare trebuie să difere:"; if px same strip-0.png strip-$1-4.png; then echo "pagina nu s-a derulat, deci nu dovedește nimic"; false; fi; rm strip-0.png strip-$1-[134].png
}
clock_strip() {
  local m; seed 's.nl=Date.now();s.items=Array.from({length:14},(_,i)=>i%2?{id:"s"+i,g:"sub",t:"sub",n:"Abonament"+i,p:20+i,c:"m",d:d(2+i)}:{id:"p"+i,g:"per",t:"prog",n:"Programare"+i,d:d(2+i)}).concat({id:"an",g:"per",t:"prog",n:"Departe",d:d(365)})'
  for m in no yes; do
    adb shell cmd uimode night $m; sleep 4; fresh; ui find "Adaugă un termen" >/dev/null; sleep 2; strip agenda-$m
    ui tap "Agendă" --last; ui find "Ce vezi" >/dev/null; sleep 1; shot strip-menu-$m; back; ui more Programare4 --last; ui tap "Editează"; ui find "Nume sau titlu" >/dev/null; sleep 1; shot strip-sheet-$m; back
    fresh; ui tap "Mai mult" --last; sleep 1; strip more-$m; fresh; ui tap "Mai mult" --last; ui tap '^Banii mei' --re; sleep 2; strip money-$m; fresh; ui tap "Mai mult" --last; ui tap "Notificări" --has --scroll; sleep 2; strip notif-$m
  done; adb shell cmd uimode night no; sleep 3; fresh; ui find Departe --scroll >/dev/null; up 800; ui find "în 365 de zile" >/dev/null; shot days-365
}
clock_strip_end() { adb shell cmd uimode night no; sleep 2; }
try clock_strip "derulate, zi și noapte: nimic sub ceas; „365 de zile”"
clock_strip_end

# sized <densitate|reset> <mărimea textului> <ce se face>: 1080 px la 540 dpi = 320 dp
sized() { adb shell wm density $1; adb shell settings put system font_scale $2; sleep 3; "${@:3}"; }
plain() { adb shell wm density reset; adb shell settings put system font_scale 1.0; sleep 3; }
tight_text() {
  seed ''; new_form; write 1 "RCA Logan 12 martie 450 lei"; hidekb; sleep 1; shot $1-quick; ui tap "Completează" --scroll; sleep 3; hidekb; from_top; shot $1-filled
  fresh; new_form; write 1 "RCA Logan 12 martie 450 lei"; hidekb; press_save; from_top; nothing_saved; shot $1-save-reads; press_save; chk 's.items.length===1 && s.items[0].p===450'
}
text_narrow() { sized 540 1.0 tight_text narrow; }
try text_narrow "din text, la 320 dp"
text_large() { sized reset 2.0 tight_text large; }
try text_large "din text, cu cel mai mare text al telefonului"
text_both() { sized 540 2.0 tight_text both; }
try text_both "din text, la 320 dp cu cel mai mare text"
plain

signed_out() {
  empty_phone; seed "s.nt.push=true;s.items=[$DEN}]"; new_form; down; ui find "Poți atașa polița sau contractul după ce salvezi termenul." --scroll >/dev/null; shot docs-new-item
  fresh; form Dentist; write 1 TextulMeu; hidekb; down; ui find "Documentele se păstrează în contul tău, ca să le ai pe orice telefon." --scroll >/dev/null; ui absent "Alege un fișier"; sleep 1; look docs-signed-out "Documentele se păstrează"
  ui tap "Conectează-te" --scroll; ui find "Conectează-te ca să atașezi documente. Le găsești apoi pe orice telefon." >/dev/null; hidekb; shot docs-why; login ana@test.ro
  chk 's.acct?.e==="ana@test.ro" && f("Dentist")'; ui find "Alege un fișier" >/dev/null; sleep 3; ui absent "Vrei să-ți amintim la timp?"; shot docs-back-in-form
  add_file polita.pdf; ui find "Document atașat" >/dev/null; save; ui find "Vrei să-ți amintim la timp?" >/dev/null; ui tap "Mai târziu"; chk 's.items.length===1 && f("TextulMeu").att.length===1'; json _files 'x.length===1'
}
try signed_out "fără cont: textul de sub documente, conectarea peste formular, întoarcerea cu ce era scris"

item_gone() {
  empty_phone; post _seed "{\"rev\":70,\"refresh\":\"rt-proba-4c\",\"state\":{\"onb\":true,\"at\":$(date +%s)000,\"items\":[{\"id\":\"q1\",\"g\":\"per\",\"t\":\"prog\",\"n\":\"DinCont\",\"d\":\"$(D 9)\"}]}}"
  seed "s.items=[$DEN}]"; form Dentist; write 1 TextulMeu; hidekb; down; ui tap "Conectează-te" --scroll; ui find "Cont LaTimp" >/dev/null; login ana@test.ro; ui tap "Folosește agenda din cont" --scroll
  chk 's.acct?.e==="ana@test.ro" && f("DinCont") && !f("Dentist")'; press_save; ui find "Termenul nu mai e în agendă, deci nu se poate salva." >/dev/null; adb exec-out screencap -p > item-gone.png
  ui find "Notă (opțional)" >/dev/null; chk 's.items.length===1' # formularul e tot deschis, nimic adăugat
}
try item_gone "termenul dispărut odată cu agenda din cont: „Salvează” spune de ce nu se poate, formularul rămâne"

# no_copies: aplicația a ținut documente adevărate în mână, dar nicio copie nu a rămas în fișierele ei. Martorii: un PDF și o poză puse acum în cache, singurele pe care căutarea are voie să le găsească
no_copies() {
  local f left; stop_app
  for f in polita.pdf poza.jpg; do adb push $f /data/local/tmp/martor >/dev/null; adb shell "run-as $W sh -c 'mkdir -p cache && cat /data/local/tmp/martor > cache/martor-$f'"; done
  app_files app.tmp; left=$(cd app.tmp; grep -rlaE '%PDF-|JFIF|Exif' . | sort | paste -sd' '); adb shell "run-as $W rm cache/martor-polita.pdf cache/martor-poza.jpg"; rm -r app.tmp
  echo "Documente în fișierele aplicației, cu tot cu martorii: [$left]"; [ "$left" = "./cache/martor-polita.pdf ./cache/martor-poza.jpg" ]
}
# opened <nume> <id>: atingerea ajunge în browser, care chiar cere fișierul de la adresa semnată
opened() {
  local mark; mark=$(log_size); ui tap "$1" --scroll
  lchk "(a=>a.some(x=>x.m==='POST'&&x.p==='/storage/v1/object/sign/attachments/$A/$2'&&x.s===200)&&a.some(x=>x.m==='GET'&&x.p==='/storage/v1/object/sign/attachments/$A/$2'&&x.s===200))(l.slice($mark))"
  front | grep com.android.chrome; sleep 4; if ui tap "No thanks" --once 2>/dev/null; then sleep 2; fi; shot docs-open-${1%.*}; start; in_app
}
docs() {
  local i1 i2; signed "s.items=[$DEN}]"; docs_of Dentist; ui find "PDF sau poză, cel mult 3, sub 5 MB." --has >/dev/null; look docs-none "Alege un fișier"
  ui tap "Alege un fișier"; reach polita.pdf; shot picker; ui texts | grep -E 'polita|poza|notite|fals|mare' || true; ui tap polita.pdf --last; in_app; ui find "Document atașat" >/dev/null
  json _files "x.length===1 && /^$A\/[0-9a-f]{32}$/.test(x[0].name) && x[0].type==='application/pdf' && x[0].size===$(stat -c %s polita.pdf)"
  add_file poza.jpg; ui find poza.jpg >/dev/null; ui find "Document atașat" >/dev/null; sleep 1; look docs-two "Documente atașate"
  two='f("Dentist").att.length===2 && f("Dentist").att.every(a=>/^[0-9a-f]{32}$/.test(a.id)) && JSON.stringify(f("Dentist").att.map(a=>[a.n,a.t]))===JSON.stringify([["polita.pdf","pdf"],["poza.jpg","img"]])'
  chk "$two"; rchk "$two"; i1=$(at_id Dentist 0); i2=$(at_id Dentist 1); files_are "['$A/$i1','$A/$i2']"
  curl -sf $FAKE/_file/$A/$i1 | cmp - polita.pdf # PDF-ul, neschimbat
  curl -sf $FAKE/_file/$A/$i2 > sus.jpg; json _files "x.find(f=>f.name==='$A/$i2').type==='image/jpeg' && x.find(f=>f.name==='$A/$i2').size===$(stat -c %s sus.jpg)"
  exiftool -a -G1 -s sus.jpg; exiftool -s3 -ImageSize sus.jpg | grep -qx 1200x1600; if private_tags sus.jpg; then echo "poza trimisă are date din fișier"; false; fi
  if grep -aqE 'AparatulProbei|OrasulProbei|Exif' sus.jpg; then echo "poza trimisă are text din fișier"; false; fi
  px color sus.jpg 600 200 255 0 0; px color sus.jpg 300 1200 0 255 0; px color sus.jpg 900 1200 0 0 255; ffmpeg -v error -y -i sus.jpg docs-uploaded.png # dreaptă, nici întoarsă, nici în oglindă
  fresh; ui tapin Dentist "Documente atașate: 2" --last --dry >/dev/null; sleep 1; docs_of Dentist; ui find polita.pdf >/dev/null; ui find poza.jpg >/dev/null; chk "$two"; files_are "['$A/$i1','$A/$i2']"
  opened polita.pdf $i1; ui find polita.pdf >/dev/null; opened poza.jpg $i2
  offline; ui tap polita.pdf; ui find "Documentul se deschide doar cu internet." >/dev/null; front | grep -q $W; shot docs-offline; online
  no_copies
}
net_end() { online; }
try docs "un PDF și o poză culcată, cu loc, alese din selectorul sistemului: pe server în dosarul contului; rămân după repornire și se deschid în browser"
net_end

undo_keeps() {
  local mark; signed "s.items=[$DEN,$DOCS}]" $H1 $H2; mark=$(log_size)
  del Dentist; undo undo; two="s.items.length===1 && f('Dentist').att.map(a=>a.id).join()==='$H1,$H2'"; chk "$two"
  until_s $((T0 + 25)); still $H1 $H2; chk "$two"; echo "Ștergere, „Anulează”: la 25 s fișierele sunt pe server"
  for i in 1 2; do del Dentist; undo; chk "$two"; done; until_s $((T0 + 25)); still $H1 $H2; chk "$two"; rchk "$two"
  lchk "!l.slice($mark).some($erased)"
  # și verificarea prinde o ștergere: aceleași fișiere, fără „Anulează”
  del Dentist; sleep 1; still $H1 $H2; chk 's.items.length===0'; files_are '[]'; echo "Fără „Anulează”: șterse după $((SECONDS - T0)) s"; [ $((SECONDS - T0)) -ge 8 ]; ui absent "Anulează"
  lchk "(a=>{const e=a.find($erased),i=a.indexOf(e);return i>0&&a.slice(0,i).some(x=>x.m==='PATCH'&&x.p==='/rest/v1/user_state'&&x.s===200&&!x.empty)})(l.slice($mark))"; rchk 's.items.length===0' # întâi agenda, apoi fișierele
}
try undo_keeps "ștergere și „Anulează”, o dată și de două ori: fișierele rămân; fără „Anulează” dispar după câteva secunde"

removal() {
  signed "s.items=[$DEN,$DOCS}]" $H1 $H2; docs_of Dentist; ui tap "Scoate: poza.jpg"; gone poza.jpg; T0=$SECONDS; chk "f('Dentist').att.map(a=>a.id).join()==='$H1'"; sleep 1; still $H1 $H2; files_are "['$A/$H1']"; echo "„Scoate”: șters după $((SECONDS - T0)) s"
  # fără rețea: cu aplicația deschisă, apoi cu aplicația oprită înainte să revină rețeaua
  signed "s.items=[$DEN,att:[{id:'$H1',n:'polita.pdf',t:'pdf'}]},$VAC,att:[{id:'$H2',n:'poza.jpg',t:'img'}]},{id:'p13',g:'per',t:'prog',n:'Analize',d:d(30),rep:0,note:'',att:[{id:'$H3',n:'analize.pdf',t:'pdf'}]}]" $H1 $H2 $H3
  offline; del Dentist; until_s $((T0 + 20)); still $H1 $H2 $H3; online; files_are "['$A/$H2','$A/$H3']"; echo "Rețeaua a revenit: șters"; rchk 's.items.length===2'
  offline; del Vaccin; until_s $((T0 + 6)); closed; online; sleep 5; still $H2 $H3; start; files_are "['$A/$H3']"; rchk 's.items.length===1 && f("Analize").att.length===1'
}
try removal "„Scoate”, apoi ștergerea fără rețea: se face la revenirea ei, și dacă aplicația a fost oprită între timp"
net_end

refused() {
  local mark seen last now f i; signed "s.items=[$DEN}]"; mark=$(log_size); form Dentist; write 1 TextulMeu; hidekb; down; ui find "Documente atașate" --scroll >/dev/null
  add_file mare.pdf; ui find "Fișierul are peste 5 MB." >/dev/null; sleep 1; shot refuse-big
  add_file fals.pdf; ui find "Fișierul nu se poate citi pe acest telefon. Alege un PDF sau o poză JPG ori PNG." >/dev/null; sleep 1; look refuse-type "Fișierul nu se poate citi"
  # un text nu se poate alege: selectorul arată doar PDF-uri și imagini
  ui tap "Alege un fișier"; reach polita.pdf; adb shell ls /sdcard/Download/notite.txt; seen=; last=
  for i in $(seq 12); do now=$(ui texts); seen+=$now; if [ "$now" = "$last" ]; then break; fi; last=$now; adb shell input swipe 540 1900 540 900 600; sleep 1; done; [ "$now" = "$last" ] # până la capătul listei
  shot picker-end; echo "Oferite de selector: $(grep -oE 'text="[^"]*\.(pdf|jpg|txt)"' <<<"$seen" | sort -u | paste -sd' ')"; for f in polita.pdf mare.pdf fals.pdf poza.jpg; do grep -qF "\"$f\"" <<<"$seen"; done; if grep -qF notite.txt <<<"$seen"; then echo "selectorul oferă și un text"; false; fi
  front | grep documentsui; back; in_app
  offline; add_file polita.pdf; ui find "Nu am putut încărca fișierul. Verifică internetul." >/dev/null; sleep 1; shot refuse-offline; ui absent polita.pdf; online
  still; chk '!(f("Dentist").att||[]).length'; lchk "!l.slice($mark).some(x=>x.m==='POST'&&x.p.startsWith('/storage/'))" # niciun fișier trimis
  add_file polita.pdf; ui find "Document atașat" >/dev/null; json _files 'x.length===1'; chk 'f("Dentist").att.length===1' # după refuzuri, alegerea merge
  save; chk 'f("TextulMeu").att.length===1 && s.items.length===1' # ce era scris în formular a rămas
}
try refused "fișier prea mare, fals sau fără internet: mesaj clar, formularul și textul rămân"
net_end

pin_picker() {
  local x y; signed "s.items=[$DEN}]"; more; new_pin; ui tap "Agendă" --last; form Dentist; write 1 TextulMeu; hidekb; down; ui find "Documente atașate" --scroll >/dev/null; sleep 1; shot pin-form
  ui tap "Alege un fișier" --scroll; reach polita.pdf; sleep 1; shot pin-picker; read -r x y < <(ui find polita.pdf --last)
  film pin-pick adb shell input tap $x $y; pad; covered; shot pin-pad; px hidden pin-form.png pin-pick.mp4 10 pin-pad.png
  pin 1234; gone "Introdu PIN-ul"; ui find polita.pdf >/dev/null; chk 'f("Dentist").att.length===1'; json _files 'x.length===1'; sleep 1; shot pin-back
  # ieșire cu selectorul deschis, întoarcere de pe ecranul principal
  ui tap "Alege un fișier" --scroll; in_picker; home; snap pin-recents; film pin-return start; sleep 1; shot pin-return; echo "După întoarcere: $(front)"; pad; covered; px hidden pin-form.png pin-return.mp4 10 pin-pad.png
  pin 1234; gone "Introdu PIN-ul"; ui find polita.pdf --scroll >/dev/null; add_file poza.jpg; pad; covered; pin 1234; gone "Introdu PIN-ul"; ui find poza.jpg >/dev/null; json _files 'x.length===2'
  save; chk 'f("TextulMeu").att.length===2'
  no_copies
}
try pin_picker "PIN cât selectorul e deschis: nimic la vedere înainte de el, apoi formularul la loc"

looks() {
  signed "s.cars=[{id:'k1',n:'Logan'}];s.items=[{id:'r1',g:'auto',t:'rca',n:'Logan',car:'k1',d:d(24),rep:12,p:450,note:'',$DOCS},$DEN,att:[{id:'$H3',n:'$LUNG',t:'pdf'}]}]" $H1 $H2 $H3
  ui tapin "RCA · Logan" "Documente atașate: 2" --last --dry >/dev/null; sleep 5; look card-tag "RCA · Logan"
  adb shell cmd locale set-app-locales $W --locales en-US; sleep 4; ui find "Attached documents: 2" --scroll >/dev/null; shot en-tag
  ui tap "Add a due date"; ui tap "Something else" --last; ui find "Quick add from text" >/dev/null; sleep 1; shot en-quick; down; ui find "You can attach the policy or contract after saving the date." --scroll >/dev/null; shot en-new-item; back
}
english_end() { adb shell cmd locale set-app-locales $W --locales ro-RO; sleep 3; }
try looks "agrafa și numărul pe card, zi și noapte; în engleză"
english_end

tight_docs() {
  local f n s2 TALL=--tallest
  signed "s.items=[$DEN,att:[{id:'$H1',n:'$LUNG',t:'pdf'},{id:'$H2',n:'poza.jpg',t:'img'}]}]" $H1 $H2
  ui tapin Dentist "Documente atașate: 2" --last --dry --tallest >/dev/null; sleep 1; shot $1-card
  ui more Dentist --last --tallest; ui tap "Editează"; ui find "$LUNG" --scroll >/dev/null; ui find "Alege un fișier" --scroll >/dev/null; sleep 1; shot $1-docs
  for f in "$LUNG" poza.jpg; do n=$(ui find "$f" --box); s2=$(ui find "Scoate: $f" --box); echo "$f: $n; „Scoate”: $s2"; [ "$(cut -d' ' -f3 <<<"$n")" -le "$(cut -d' ' -f1 <<<"$s2")" ]; done
}
docs_narrow() { signed ""; sized 540 1.0 tight_docs narrow; } # conectarea, dacă mai trebuie, la mărimea obișnuită
try docs_narrow "documentele la 320 dp: numele și „Scoate” nu se suprapun"
plain
docs_large() { signed ""; sized reset 2.0 tight_docs large; }
try docs_large "documentele cu cel mai mare text al telefonului"
plain
docs_both() { signed ""; sized 540 2.0 tight_docs both; }
try docs_both "documentele la 320 dp cu cel mai mare text"
plain

# Android oprește aplicația cât selectorul e deschis (memorie puțină): la întoarcere formularul nu mai e. Fișierul ales nu are voie să ajungă la alt termen
killed() {
  local p n; signed "s.items=[$DEN},$VAC}]"; form Dentist; write 1 TextulMeu; hidekb; down; ui tap "Alege un fișier" --scroll; reach polita.pdf; p=$(app_pid); [ -n "$p" ]
  for i in $(seq 20); do adb shell am kill $W; sleep 1; if [ -z "$(app_pid)" ]; then break; fi; done; [ -z "$(app_pid)" ]; front | grep documentsui; echo "Procesul $p a fost oprit cu selectorul deschis"
  ui tap polita.pdf --last; in_app; sleep 5; shot killed; ui find "Adaugă un termen" >/dev/null; ui absent "Editează"; echo "Formularul s-a închis, se vede agenda"; still; chk 's.items.length===2 && f("Dentist") && f("Vaccin") && !s.items.some(x=>(x.att||[]).length)'
  docs_of Vaccin; sleep 8; ui texts; shot killed-other-item; echo "După deschiderea altui termen: $(disk | node -e 'console.log(JSON.parse(require("fs").readFileSync(0,"utf8")).items.map(x=>x.n+": "+(x.att||[]).length).join(", "))'); pe server: $(curl -s $FAKE/_files)"
  ui absent polita.pdf; chk '!(f("Vaccin").att||[]).length'; still
  # termenul lui îl primește singur la prima deschidere, o singură dată
  save; ui more Dentist --last; ui tap "Editează"; ui find "Documente atașate" --scroll >/dev/null; sleep 8; shot killed-same-item; n=$(disk | node -e 'console.log(JSON.parse(require("fs").readFileSync(0,"utf8")).items.find(x=>x.n==="Dentist").att?.map(a=>a.id).join(" ")??"")'); echo "După deschiderea termenului lui: documente [$n]"; [[ $n =~ ^[0-9a-f]{32}$ ]]; still $n
  save; docs_of Dentist; sleep 8; still $n; chk '!(f("Vaccin").att||[]).length'
}
try killed "aplicația oprită de Android cât selectorul e deschis: agenda întreagă, niciun document la alt termen"

other_account() {
  local mark token; signed "s.items=[$DEN,$DOCS}]" $H1 $H2; ui tap "Mai mult" --last; ui tap "Gestionează" --last --scroll; ui find "Contul tău" >/dev/null; ui tap "Deconectează-te" --scroll; sleep 1; ui tap "Apasă din nou ca să te deconectezi" --scroll
  chk "!s.acct && f('Dentist').att.length===2"; still $H1 $H2; ui tap "Agendă" --last; docs_of Dentist; ui find "Documentele atașate le vezi după ce te conectezi la cont." >/dev/null; ui absent polita.pdf; sleep 1; shot docs-hidden
  account u-mama mama@test.ro; ui tap "Conectează-te" --scroll; login mama@test.ro; chk 's.acct?.e==="mama@test.ro"'; ui find polita.pdf >/dev/null; mark=$(log_size)
  ui tap polita.pdf; ui find "Nu am putut deschide documentul." >/dev/null; front | grep -q $W; shot docs-other-account
  lchk "(a=>a.some(x=>x.p==='/storage/v1/object/sign/attachments/u-mama/$H1'&&x.s===400)&&!a.some(x=>x.p.includes('/$A/')||x.m==='GET'&&x.p.startsWith('/storage/')))(l.slice($mark))"
  ui tap "Scoate: polita.pdf"; chk 'f("Dentist").att.length===1'; sleep 12; lchk "l.slice($mark).some($erased)"; still $H1 $H2 # „Scoate” al altui cont nu atinge fișierul Anei
  token=$(curl -s -X POST $FAKE/auth/v1/verify -d '{"email":"mama@test.ro","token":"12345678"}' | node -e 'console.log(JSON.parse(require("fs").readFileSync(0,"utf8")).access_token)')
  curl -s -X POST $FAKE/storage/v1/object/sign/attachments/$A/$H1 -H "apikey: anon" -H "Authorization: Bearer $token" -d '{"expiresIn":120}' | grep '"404"'
}
other_end() { account $A ana@test.ro; adb shell pm clear $W; adb shell cmd locale set-app-locales $W --locales ro-RO; }
try other_account "alt cont pe același telefon: vede numele, nu primește fișierul și nu îl poate șterge"
other_end


# ieșirea din cont la câteva secunde după o ștergere: „Anulează” dispare odată cu sesiunea; locul lui pe ecran e liber înainte să treacă cele 5 s
signout_undo() {
  local m g o now t
  for t in 1 2 3; do
    signed "s.items=[$DEN,$DOCS},$VAC}]" $H1 $H2; m=$(ui tap "Mai mult" --last); g=$(ui tap "Gestionează" --last); ui find "Contul tău" >/dev/null; sleep 1; o=$(ui find "Deconectează-te"); back; ui tap "Agendă" --last
    del Dentist; now=$(date +%s%3N); adb shell "sleep 0.5; input tap $m; sleep 0.4; screencap -p /data/local/tmp/tab.png & sleep 0.3; input tap $g; sleep 0.5; input tap $o; sleep 0.65; input tap $o; wait"
    while [ $(($(date +%s%3N) - now)) -lt 4600 ]; do if adb shell run-as $W cat files/buzunar.v2.json | grep -q '"acct":null'; then break; fi; done
    adb exec-out screencap -p > signout-early.png; now=$(($(date +%s%3N) - now)); echo "Ieșit din cont și fotografiat la $now ms după ștergere"; chk '!s.acct && !f("Dentist") && f("Vaccin")'
    if [ $now -lt 4800 ]; then break; fi; echo "prea târziu, „Anulează” ar fi dispărut oricum"; [ $t -lt 3 ]
  done
  until_s $((T0 + 9)); adb exec-out screencap -p > signout-late.png; ui absent "Anulează"
  # locul barei: neagră cu o clipă înainte de ieșire, luminos imediat după (foaia contului, care se închide, poate lăsa pagina încă voalată)
  adb pull /data/local/tmp/tab.png signout-tab.png >/dev/null; px color signout-tab.png 600 2042 30 30 22; for t in early late; do px color signout-$t.png 600 2042 248 246 240; done
  files_are '[]' # ce era șters s-a șters și de pe server înainte de sfârșitul sesiunii
}
try signout_undo "ștergere, apoi ieșire din cont în câteva secunde: „Anulează” nu rămâne pe ecran, fișierele se șterg"

# numele fișierelor, ce s-a scris și adresele semnate nu intră în jurnalul aplicației
traces() {
  local uid; stop_app; adb logcat -d > log.tmp; grep -q documente-start log.tmp; lchk 'l.some(x=>x.m==="POST"&&x.p.startsWith("/storage/v1/object/attachments/")&&x.s===200)' # jurnalul ajunge până la început, iar pe drum s-au trimis documente
  uid=$(adb shell pm list packages -U $W | tr -d '\r' | sed 's/.*uid://'); adb logcat -d -b main,system,crash --uid $uid > log.tmp; echo "Rânduri ale aplicației (uid $uid) în jurnal: $(wc -l < log.tmp)"; [ "$(wc -l < log.tmp)" -gt 20 ]
  if grep -iE 'polita|poza|analize\.pdf|mare\.pdf|fals\.pdf|textulmeu|asigurare|rca logan|martie|[afr]t-proba|test\.ro' log.tmp; then echo "în jurnal a ajuns ceva al omului"; rm log.tmp; false; fi; rm log.tmp
}
try traces "nimic despre documente, texte sau sesiune în jurnalul aplicației"

no_crash() { gate; }
try no_crash "fără ANR sau crash"
verdict
