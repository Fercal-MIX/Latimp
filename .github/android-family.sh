# Familia (4a), ultima parte a probei 3c; se încarcă din android-lock.sh. Pornește de la o aplicație golită de Android (pm clear), deci nu depinde de pașii de dinainte.
# Ceilalți membri și celălalt telefon al contului sunt pachete făcute în node cu criptarea site-ului (android/tools/family.mjs); tot ea citește ce trimite aplicația.
# Codurile sunt ale probei. Fiecare pas pornește de la ecranul Mai mult, cu PIN-ul 1234.
CODE=ABCDE23456 CODE2=FGHJK65432 # al doilea: cel pus de celălalt telefon
AFTER=$SECRET # ce nu are voie să se vadă blocat, în pașii de aici
D() { date -d "+$1 days" +%F; }
family() { node android/tools/family.mjs "$1" $FAKE "${@:2}"; }
# packet <cod> <expresie JS cu `p`>: pachetul trimis de aplicație, decriptat cu codul site-ului; așteaptă și reluarea de după un eșec
packet() { local i; for i in $(seq 40); do if family read u-ana "$1" "$2"; then return 0; fi; sleep 2; done; echo "PACHETUL aplicației nu e cel așteptat: $2"; curl -s $FAKE/_family | cut -c1-600; return 1; }
gone_packet() { json _family '!x.some(r=>r.user_id==="u-ana")'; }
own_row() { curl -s $FAKE/_family | node -e 'console.log(JSON.stringify(JSON.parse(require("fs").readFileSync(0,"utf8")).find(r=>r.user_id==="u-ana")??null))'; }
fam_look() { SECRET="$AFTER|ABCDE|FGHJK|Familie|Family|Mama|Tata|Ana"; } # numele și codul nu se văd nici ele sub ecranul blocat
top_more() { ui tap "Agendă" --last >/dev/null; sleep 1; ui tap "Mai mult" --last >/dev/null; sleep 1; }
at_more() { fam_look; hidekb; closed; start; unlock; if ! ui find "Agendă" --once >/dev/null 2>&1; then sleep 2; if ! ui find "Agendă" --once >/dev/null 2>&1; then back; fi; fi; ui find "Agendă" >/dev/null; hidekb; top_more; } # foaia contului, rămasă de la un pas picat, revine singură
open_family() { ui tap "Gestionează" --scroll >/dev/null; ui find "Cum te numesc ceilalți?" >/dev/null; sleep 1; } # al Familiei: cardul ei e deasupra contului
close_family() { hidekb; sleep 1; back; gone "Cum te numesc ceilalți?"; }
later() { sleep 2; if ui tap "Mai târziu" --once 2>/dev/null; then sleep 1; fi; } # întrebarea despre notificări, după conectare
sees() { ui find "$1" --has "${@:2}" >/dev/null; }

fam_account() {
  adb shell log -t LaTimpProba familia-start # semnul de la care fam_secret citește jurnalul
  adb shell pm clear $W; adb shell cmd locale set-app-locales $W --locales ro-RO; curl -sf -X POST $FAKE/_fcm -d '{"on":false}' >/dev/null
  for u in u-ana u-mama u-tata; do curl -sf -X POST $FAKE/_family -d "{\"user_id\":\"$u\"}" >/dev/null; done
  # agenda din cont, cu ce nu are voie să plece la familie: nota, prețul, termenul nebifat și abonamentul
  curl -sf -X POST $FAKE/_seed -d "{\"rev\":50,\"refresh\":\"rt-proba-familie\",\"state\":{\"onb\":true,\"at\":$(date +%s)000,\"nl\":$(date +%s)000,\"nt\":{\"d\":7,\"h\":\"09:00\",\"ask\":\"x\"},\"items\":[
    {\"id\":\"p11\",\"g\":\"per\",\"t\":\"prog\",\"n\":\"Dentist\",\"d\":\"$(D 1)\",\"note\":\"NotaMea\",\"p\":98765},{\"id\":\"p12\",\"g\":\"per\",\"t\":\"prog\",\"n\":\"Vaccin\",\"d\":\"$(D 3)\"},{\"id\":\"a11\",\"g\":\"sub\",\"t\":\"sub\",\"n\":\"Netflix\",\"p\":40,\"c\":\"m\",\"d\":\"$(D 5)\"}]}}" >/dev/null
  # aceiași membri ca în docs/ref/4a
  family put u-mama $CODE Mama "Medic de familie=2" "Impozit local=20" "ITP Dacia=33" "Ziua lui Andrei=48"
  family put u-tata $CODE Tata "Factura la gaz=6" "RCA=15" "Vizită la bunici=70"
  start; ui find "Adaugă un termen" >/dev/null; more; new_pin
  top_more; sees "Împarte termenele alese"; shot fam-row
  ui tap "Împarte termenele alese" --has; sees "Pentru familie ai nevoie de un cont"; sleep 1; shot fam-no-account
  write 1 ana@test.ro; hidekb; ui tap "Am cel puțin 16 ani" --has --scroll; ui tap "Trimite e-mailul" --scroll; ui find "Verifică e-mailul" >/dev/null; hidekb
  # Android oprește aplicația cât se citește e-mailul
  fam_look; closed; start; unlock; ui find "Verifică e-mailul" >/dev/null; write 1 12345678; hidekb; ui tap "Conectează-te" --scroll
  sees "Creezi un cod și îl dai celor apropiați" # înapoi la Familie, singură
  chk 's.acct.e==="ana@test.ro" && f("Dentist") && !s.fam'; hidekb; sleep 5; shot fam-empty; night fam-empty-night "Ai deja un cod?"
  close_family; later
}
try fam_account "fără cont, Familia cere contul; după conectare, și cu aplicația oprită între timp, se deschide ea"

fam_code() {
  local top box types; at_more; ui tap "Împarte termenele alese" --has; ui find "Ai deja un cod?" >/dev/null
  write 1 Ana; write 2 abcd-23; hidekb; ui tap "Intră în familie" --scroll; says '^Codul are 10 caractere'; sleep 1; shot fam-code-bad
  [ "$(own_row)" = null ]
  write 2 abcde23456; kb; sleep 1; shot fam-keyboard
  top=$(kb_top); box=$(ui edit 2 --box); echo "tastatura începe la $top; câmpul codului: $box"; [ "${box##* }" -le "$top" ]
  # ce a cerut câmpul de la tastatura deschisă acum: majuscule (0x1000), fără corectare automată (0x8000)
  types=$(adb shell dumpsys input_method | tr -d '\r' | grep -A3 'mInputEditorInfo' | grep -oE 'inputType=0x[0-9a-f]+' | sort -u); echo "$types"
  [ -n "$types" ] || { adb shell dumpsys input_method | grep -B3 'inputType='; false; }
  node -e 'process.exit(process.argv[1].match(/0x[0-9a-f]+/g).map(Number).every(t=>t&0x1000&&!(t&0x8000))?0:1)' "$types"
}
try fam_code "codul prea scurt e explicat; câmpul codului se vede deasupra tastaturii și cere majuscule, fără corectare"

fam_join() {
  at_more; ui tap "Împarte termenele alese" --has; ui find "Ai deja un cod?" >/dev/null; write 1 Ana; write 2 abcde23456
  hidekb; adb shell wm user-rotation lock 1; sleep 4; hidekb; shot fam-landscape; adb shell input swipe 1200 900 1200 300 500; sleep 1; shot fam-landscape-down; ui find abcde23456 >/dev/null; adb shell wm user-rotation lock 0; sleep 4; hidekb
  [ "$(ui edit 1 --text)" = Ana ]; [ "$(ui edit 2 --text)" = abcde23456 ]; hidekb; sleep 1; shot fam-typed
  home; film fam-lock-join start; pad; covered; shot fam-pad; pin 1234; gone "Introdu PIN-ul"; hidekb
  [ "$(ui edit 1 --text)" = Ana ]; [ "$(ui edit 2 --text)" = abcde23456 ]; hidekb
  ui tap "Intră în familie" --scroll; sees "ABCDE-23456"; sees "Mai sunt 2 persoane în familie." --scroll
  chk "s.fam.code==='$CODE' && s.fam.who==='Ana'"; packet $CODE 'p.w==="Ana" && p.it.length===0 && p.gc.length===0' # nimic bifat, nimic trimis
  close_family; open_family; shot fam-sheet; night fam-sheet-night "ABCDE-23456"
  for i in 1 2; do adb shell input swipe 540 1900 540 1000 300; done; shot fam-sheet-bottom
  px hidden fam-typed.png fam-lock-join.mp4 25 fam-pad.png # înainte de deschidere filmul arată lansatorul, al cărui fundal închis seamănă cu voalul foii (17%); foaia însăși ar da aproape 100%
}
try fam_join "codul scris cu litere mici și fără liniuță; rotirea și blocarea păstrează ce e scris"

fam_card() {
  local rows
  at_more; ui card "Mama · Medic de familie" "^$(short "$(D 2)")" >/dev/null; sees "3 persoane"
  # exact primele șase termene ale celor doi, după dată; al șaptelea („Vizită la bunici”) nu încape
  rows=$(ui texts | grep -oE 'text="(Mama|Tata) · [^"]*"' | cut -d'"' -f2); echo "$rows"
  [ "$rows" = "$(printf '%s\n' "Mama · Medic de familie" "Tata · Factura la gaz" "Tata · RCA" "Mama · Impozit local" "Mama · ITP Dacia" "Mama · Ziua lui Andrei")" ]
  sleep 5; shot fam-card; night fam-card-night "Medic de familie"
}
try fam_card "cardul cu termenele celorlalți, criptate de codul site-ului"

fam_share() {
  at_more; ui tap "Agendă" --last; ui more Dentist --last; ui tap "Editează"; sees "Distribuie cu familia" --scroll; sleep 1; shot fam-check
  ui tap "Distribuie cu familia" --has; sleep 1; shot fam-check-on; ui tap "Salvează" --scroll
  chk 'f("Dentist").sh===true && !f("Vaccin").sh && !f("Netflix").sh'
  packet $CODE "p.w==='Ana' && p.it.length===1 && Object.keys(p.it[0]).sort().join()==='a,d,g,n,rep,t' && p.it[0].n.includes('Dentist') && p.it[0].d==='$(D 1)' && !/NotaMea|98765|Vaccin|Netflix/.test(JSON.stringify(p))"
  ui card Dentist distribuit --scroll >/dev/null; sleep 6; shot fam-tag
}
try fam_share "doar termenul bifat pleacă: titlul și data, fără notă și preț"

fam_lock() {
  at_more; open_family; write 1 AnaMaria; kb; sleep 1; shot fam-lock-typed
  home; film fam-lock start; pad; covered; shot fam-pad-2
  if kb_shown; then echo "tastatura foii e peste ecranul blocat"; false; fi
  pin 1234; gone "Introdu PIN-ul"; hidekb; sees "ABCDE-23456"; [ "$(ui edit 1 --text)" = AnaMaria ]
  close_family; chk 's.fam.who==="AnaMaria"'; packet $CODE 'p.w==="AnaMaria" && p.it.length===1'
  px hidden fam-lock-typed.png fam-lock.mp4 10 fam-pad-2.png
}
try fam_lock "blocarea cu foaia și codul la vedere: niciun cadru, iar numele scris rămâne"

fam_clip() {
  at_more; open_family; ui tap "Copiază invitația"
  ui find '^•+$' --re --all >/dev/null; ui absent "Intră în familia mea" --has --all # Android 15 arată mereu previzualizarea: fără puncte, invitația ar fi la vedere
  adb exec-out screencap -p > fam-clip.png; ui find "Invitația a fost copiată" >/dev/null
}
try fam_clip "previzualizarea din clipboard nu arată codul"

fam_elsewhere() {
  local row mark; fam_look; closed
  family put u-ana $CODE2 Ana "Dentist=1" "AltTelefon=9"; family put u-mama $CODE2 Mama "Medic de familie=2"; row=$(own_row); mark=$(log_size)
  at_more; open_family; sees "Codul de familie a fost schimbat pe alt telefon"; ui absent "ABCDE-23456" --has; ui absent "Copiază invitația"; hidekb; sleep 5; shot fam-elsewhere; night fam-elsewhere-night "Codul de familie a fost schimbat"
  write 1 Ana; close_family; chk 's.fam.who==="Ana"' # o schimbare care altfel ar trimite pachetul
  sees "Codul de familie a fost schimbat"; shot fam-card-elsewhere; sleep 5
  lchk "(a=>a.some(x=>x.p==='/rest/v1/family_blobs'&&x.m==='GET'&&x.s===200)&&!a.some(x=>x.p==='/rest/v1/family_blobs'&&x.m!=='GET'))(l.slice($mark))"; [ "$(own_row)" = "$row" ]
  open_family; write 2 fghjk65432; hidekb; ui tap "Intră în familie" --scroll; sees "FGHJK-65432"; sees "Mai este o persoană în familie." --scroll
  chk "s.fam.code==='$CODE2'"; packet $CODE2 'p.w==="Ana" && p.it.length===1'
}
try fam_elsewhere "codul schimbat pe alt telefon: pachetul lui nu e atins, foaia cere codul nou"

fam_account_out() {
  local mark; mark=$(log_size); at_more
  sees "Mama · Medic de familie"; ui tap "Gestionează" --last; ui find "Contul tău" >/dev/null; ui tap "Deconectează-te" --scroll; sleep 1; ui tap "Apasă din nou ca să te deconectezi" --scroll
  chk "!s.acct && s.fam.code==='$CODE2' && f('Dentist').sh===true"; gone_packet; json _family 'x.length===2'
  lchk "(a=>{const i=a.findIndex(x=>x.m==='DELETE'&&x.p==='/rest/v1/family_blobs'&&x.s===204),k=a.findIndex(x=>x.p==='/auth/v1/logout');return i>=0&&k>i})(l.slice($mark))"
  at_more; open_family; sees "Nu ești conectat la cont"; hidekb; shot fam-signed-out; close_family
  ui tap "Creează un cont sau conectează-te" --has --scroll; ui find "Cont LaTimp" >/dev/null; write 1 ana@test.ro; hidekb; ui tap "Trimite e-mailul" --scroll
  ui find "Verifică e-mailul" >/dev/null; write 1 12345678; hidekb; ui tap "Conectează-te" --scroll; ui tap "Folosește agenda din cont" --scroll
  chk "s.acct.e==='ana@test.ro' && s.fam.code==='$CODE2'"; packet $CODE2 'p.w==="Ana" && p.it.length===1'
  later; at_more; sees "Mama · Medic de familie"; sees "2 persoane"
}
try fam_account_out "ieșirea din cont șterge pachetul; reconectarea îl pune la loc"

fam_rotate() {
  local new; at_more; open_family; ui tap "Schimbă codul" --scroll; says '^Apasă din nou: codul nou'; sleep 1; shot fam-rotate-again
  curl -sf -X POST $FAKE/_down -d '{"down":true}' >/dev/null
  ui tap '^Apasă din nou: codul nou' --re; sees "Codul s-a schimbat."; shot fam-rotated
  new=$(disk | node -e 'console.log(JSON.parse(require("fs").readFileSync(0,"utf8")).fam.code)'); echo "$new" > fam-code.tmp; [[ $new =~ ^[A-HJ-NP-Z2-9]{10}$ ]]; [ "$new" != $CODE2 ]
  close_family; open_family; sees "${new:0:5}-${new:5}"; sees "Nu am putut trimite sau citi termenele acum."; hidekb; sleep 1; shot fam-failed
  curl -sf -X POST $FAKE/_down -d '{"down":false}' >/dev/null
  home; start; unlock; packet "$new" 'p.w==="Ana" && p.it.length===1' # cel vechi nu mai e: rândul e unul singur
  sees "Nu e nimeni altcineva în familie acum."; gone "Nu am putut trimite sau citi termenele acum." --has; hidekb; sleep 1; shot fam-alone
  close_family; sees "Încă nu a distribuit nimeni un termen."; ui absent "Mama" --has; sleep 5; shot fam-card-empty
}
fam_rotate_end() { curl -sf -X POST $FAKE/_down -d '{"down":false}' >/dev/null; }
try fam_rotate "codul schimbat cu serverul căzut: rămâne valabil și pleacă la revenire"
fam_rotate_end

fam_english() {
  fam_look; at_more; adb shell cmd locale set-app-locales $W --locales en-US; sleep 4
  ui find "Manage" --scroll >/dev/null; shot fam-card-en; ui tap "Manage" --scroll; sees "Your family code."; hidekb; sleep 1; shot fam-sheet-en
}
try fam_english "în engleză"
looks_end

fam_leave() {
  at_more; open_family; ui tap "Ieși din familie" --scroll; sees "Apasă din nou ca să ieși" --scroll; sleep 1; shot fam-leave-again
  packet "$(cat fam-code.tmp)" 'p.it.length===1' # prima apăsare nu face nimic
  ui tap "Apasă din nou ca să ieși" --has; sleep 1.5; adb exec-out screencap -p > fam-left.png
  gone_packet; json _family 'x.length===2'; chk '!s.fam && f("Dentist") && s.items.every(x=>!x.sh)'; rchk 'f("Dentist") && s.items.every(x=>!x.sh) && !("fam" in s)'
  sees "Împarte termenele alese"; ui tap "Agendă" --last; ui card Dentist 'Programare' --scroll >/dev/null; ui absent distribuit --has; sleep 1; shot fam-no-tag
  # invitația copiată mai devreme, lipită întreagă: rămâne doar codul
  top_more; ui tap "Împarte termenele alese" --has; ui find "Ai deja un cod?" >/dev/null; ui absent "Ce ai bifat deja" --has; ui edit 2 >/dev/null; adb shell input keyevent 279; sleep 1; [ "$(ui edit 2 --text)" = ABCDE-23456 ]; hidekb; shot fam-pasted
  ui tap "Creează codul de familie" --scroll; sees "Nu e nimeni altcineva în familie acum." --scroll
  chk "/^[A-HJ-NP-Z2-9]{10}$/.test(s.fam.code) && s.fam.code!=='$CODE' && s.fam.who==='Eu'"
  disk | node -e 'console.log(JSON.parse(require("fs").readFileSync(0,"utf8")).fam.code)' >> fam-code.tmp
  packet "$(tail -1 fam-code.tmp)" 'p.w==="Eu" && p.it.length===0' # ce fusese bifat nu trece la familia nouă
}
try fam_leave "ieșirea: pachetul dispare de pe server, eticheta de pe card; apoi o familie nouă, goală"

fam_secret() {
  local c n left last; closed; last=$(tail -1 fam-code.tmp); chk "s.fam.code==='$last'";  n=$(curl -s -X POST $FAKE/_seen -d '{"text":"u-ana"}'); echo "cereri care numesc contul: $n"; [ "$n" != '{"n":0}' ]
  echo "Calculul cheii, în aplicație:"; adb logcat -d -s LaTimp:I | grep 'family key'
  adb logcat -d > log.tmp; grep -q familia-start log.tmp # jurnalul ajunge înapoi până la primul pas al Familiei
  for c in $CODE $CODE2 $(cat fam-code.tmp); do
    [ "$(curl -s -X POST $FAKE/_seen -d "{\"text\":\"$c\"}")" = '{"n":0}' ]
    if grep -iE "$c|${c:0:5}-${c:5}" log.tmp; then echo "codul e în jurnalul telefonului"; false; fi
    left=$(adb shell "run-as $W grep -rliE '$c|${c:0:5}-${c:5}' . || true" | tr -d '\r' | sort | paste -sd' '); echo "$c: niciodată la server sau în jurnal; pe telefon în [$left]"
    if [ "$left" != "$([ $c != "$last" ] || echo ./files/buzunar.v2.json)" ]; then echo "pe telefon trebuie să fie doar codul de acum, doar în agendă"; false; fi
  done; rm log.tmp
}
try fam_secret "codurile nu au ajuns la server sau în jurnal; pe telefon e doar cel de acum, doar în agendă"
