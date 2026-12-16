# LaTimp: aplicația Android rescrisă nativ în Kotlin

**Data:** 16 decembrie 2026
**Decizia utilizatorului:** varianta A, adică Kotlin cu Jetpack Compose, doar pentru Android, construită în paralel.

## De ce

Aplicația de acum funcționează bine, iar utilizatorul nu observă nicio problemă. Motivul mutării e de viitor. Dacă aplicația prinde la public, trecerea pe o aplicație nativă Android va veni oricum, iar mai târziu ar costa mai mult. În plus, utilizatorul ceruse de la început o aplicație nativă Android. Varianta Capacitor din 5 decembrie (ecrane web într-o carcasă Android) a fost aleasă fără să i se explice clar diferența.

## Ce înseamnă succes

- Aplicația din Google Play (`ro.latimp.app`) are ecrane native Kotlin/Compose și face tot ce face versiunea Capacitor 1.41.
- Un utilizator care actualizează nu pierde nimic: agenda locală, setările, contul, PIN-ul, Familia, widgetul și memento-urile.
- Contul se folosește în continuare pe telefon și pe site, cu aceleași date, în ambele sensuri.

## Obiective

1. **Paritate de funcții** cu versiunea Android 1.41 (lista de mai jos). Nu se pierde nimic din ce există.
2. **Aceeași identitate vizuală**, după regulile din `latimp-context`:
   - paleta „Pădure și Teracotă” pentru Control și „Grafit și Ocru” pentru gratuit;
   - simbolul și greutățile de text 800, 700 și 400;
   - animații doar ca răspuns la acțiuni, oprite la animații reduse.
3. **Comportament Android nativ**: gestul și butonul Înapoi ale sistemului, tema de zi și de noapte a sistemului, mărimea textului din sistem, TalkBack, notificările native și In-App Updates de la Google Play.
4. **Același server.** Supabase (proiectul `jzcwmucmxxedvwbtzrvp`), aceleași tabele, reguli RLS, funcții RPC și funcții de pe server. Schimbările pe server se fac doar dacă aplicația nativă nu poate funcționa fără ele.
5. **Româna și engleza**, cu aceleași texte ca acum.
6. **Regulile aplicației** (termene, reînnoiri, planuri, limite, criptarea Familiei) stau într-un modul Kotlin simplu, fără dependențe Android. Așa pot fi refolosite mai târziu pentru iPhone (Kotlin Multiplatform).

## Ce nu intră

- Aplicația de iPhone, site-ul (PWA), panoul de administrare. Acestea rămân web, ca acum.
- Funcții noi. Rescrierea copiază ce există.
- Schimbarea formatului datelor de pe server.

## Ce ar însemna eșec, chiar dacă aplicația „merge”

- Utilizatori care își pierd agenda la actualizare.
- Date stricate în cont din cauza unui format scris diferit de site, astfel că site-ul nu le mai citește sau le pierde.
- Familia nu mai poate decripta datele criptate de site, sau invers.
- Securitate mai slabă: chei sau secrete în aplicație, sesiune păstrată nesigur, pași de verificare a planurilor sărite.
- Respingere la examinarea Google Play sau aplicație vizibil mai lentă decât acum.

## Constrângeri

- **Compilarea se face doar în GitHub Actions.** Mediul de lucru nu are acces la rețea pentru Gradle sau Maven, deci fiecare compilare și fiecare test trece printr-o rulare în Actions. Probele pe ecran se fac pe emulatorul din Actions (capturi), apoi pe telefonul utilizatorului.
- **Aceeași cheie de semnare și același `appId`**, din secretele `PLAY_*` existente. Altfel nu poate fi actualizare peste aplicația instalată. `versionCode` trebuie să fie mai mare decât al ultimei versiuni Capacitor.
- **Formatul stării e comun cu site-ul.** Starea se păstrează local ca `buzunar.v2` și pe server în `user_state.state`. Kotlin trebuie să o citească și să o scrie în același format JSON și să păstreze neschimbate câmpurile pe care nu le cunoaște, pentru că site-ul poate adăuga câmpuri noi oricând.
- **Criptarea Familiei trebuie să fie identică cu cea de pe site, octet cu octet:**
  - PBKDF2-SHA-256, 120.000 de iterații;
  - sarea „buzunar-fam-k1” pentru cheia AES-GCM de 256 de biți și sarea „buzunar-fam-h1” pentru amprentă;
  - IV de 12 octeți pus în fața textului criptat.
  Testul obligatoriu: date criptate de site se decriptează în Kotlin, și invers.
- **Accesul la planuri îl decide serverul** (`get_my_access`, codurile de invitație, rate limits, plafonul AI). Aplicația nu ia singură decizii de acces.
- **Regulile existente rămân:** fără secrete în aplicație, CSP sau echivalent pentru orice fereastră web rămasă, excluderea datelor din backup (`allowBackup=false` și `lt_data_rules`) și licențele bibliotecilor fixate la versiuni exacte.
- **Actualizările OTA dispar.** Fiecare reparație trece prin examinarea Google Play. Reparațiile urgente pot fi trimise ca lansare cu prioritate ridicată prin In-App Updates.

## Variante analizate

| Variantă | Pe scurt | Cost | Decizie |
|---|---|---|---|
| **A. Kotlin și Compose, doar Android, în paralel** | Aplicație nativă nouă, lansată ca actualizare când face tot ce face cea veche | Site-ul rămâne web, deci funcțiile noi se fac de două ori | **Aleasă.** Dă exact ce a cerut utilizatorul, cu cel mai mic risc pentru utilizatorii de acum. |
| B. Kotlin Multiplatform, Android și iPhone | Același cod pentru ambele | Construcție și teste mai complicate pentru un iPhone care nu se lansează încă | Respinsă acum. Drumul rămâne deschis prin modulul de reguli separat. |
| C. Înlocuire treptată în aplicația Capacitor | Ecranele web înlocuite unul câte unul | Luni de date împărțite între ecrane native și web, cu erori greu de găsit | Respinsă. |

## Cum arată

**Module:**
- `:core`: Kotlin simplu, fără Android. Conține modelele stării (cu păstrarea câmpurilor necunoscute), regulile pentru termene și reînnoiri, Life Radar, planurile și limitele, criptarea Familiei și textele ro/en. Toate testele de reguli stau aici.
- `:data`: legătura cu Supabase prin `supabase-kt` (versiune fixă), cu autentificare OTP pe email, interogări, RPC și funcții de pe server. Mai conține stocarea locală (DataStore sau fișier JSON criptat cu o cheie din Android Keystore), sincronizarea și coada de erori trimise în `app_errors`.
- `:app`: ecranele Compose, navigarea, tema, animațiile, notificările (FCM și memento-uri locale), widgetul (portat din `LtWidget`), PIN-ul și In-App Updates.

**Codul** stă în același depozit, într-un dosar nou `android/`, cu propriul workflow în GitHub Actions. Proiectul Capacitor rămâne neatins până la înlocuire.

**Preluarea datelor la prima pornire după actualizare:**
1. **Versiunea-punte.** Ultima actualizare OTA Capacitor copiază starea locală (cheile `buzunar.v2` și `latimp.*`) într-un fișier nativ, prin pluginul `LtNative`. Utilizatorii o primesc automat înainte de lansarea aplicației Kotlin.
2. **Rezerva.** Dacă fișierul nu există, aplicația Kotlin deschide invizibil o fereastră web pe aceeași adresă internă ca înainte (`https://localhost`) și citește din ea memoria locală.
3. **Contul.** Cei cu cont au oricum datele pe server.
4. **Ordinea operațiilor.** Datele vechi nu se șterg până când preluarea nu e confirmată.

## Funcții de adus la paritate (din versiunea 1.41)

1. **Pornirea:** profilul, primul flux, onboarding-ul în 3 întrebări, Primii pași și acordurile (stocare, statistici, AI).
2. **Agenda:**
   - abonamente, facturi, mașină (ITP, rovinietă, normă Euro), documente, aniversări, personal;
   - categorii și câmpuri, perioade de probă, valute;
   - listă și calendar, filtre, căutare;
   - inelul cu următorul termen, „Ce urmează” și insula de sus;
   - termene speciale, ștergerea cu Anulează, banii pe abonamente și facturi (bule pe categorii).
3. **Adăugarea:** manual, din text, din poză (citire AI pe server), documente atașate, Life Inbox.
4. **Rezolvă:** Life Radar, Smart Renewal, Smart Snooze, rezumatul săptămânii, Life Events, recapitularea lunară, Anul tău.
5. **Memento-urile:** locale și FCM de pe server, ore sigure, pauză, istoricul notificărilor, rezumatul săptămânii pe telefon.
6. **Familia:** termene distribuite, criptate cu codul familiei.
7. **Timp liber:**
   - idei pe situații și filtre, rafinare, salvate, cadouri cu linkuri făcute de aplicație, lângă mine;
   - weekend și minivacanțe, provocarea lunii, liste de încercat, plan cu prietenii și vot pe link;
   - evenimente reale, vremea automată.
8. **Planurile:** Control (Agendă) și Scântei (Timp liber), coduri de invitație, recomandări, teste de preț, pregătirea plăților (pornite din panou).
9. **Mai mult:**
   - cont (email OTP, sincronizare, ieșire, ștergerea contului);
   - setări de afișare (temă, mărimi, animații reduse, culori după plan), blocare cu PIN;
   - copia datelor în fișier (GDPR), limba;
   - Raportează o problemă (cu răspunsuri), anunțuri din panou, textele legale, actualizări, informații.
10. **Widgetul**, cu titlurile ascunse („Termen”) când PIN-ul e activ.
11. **Legăturile cu panoul:** configurarea (`app_config`), conținutul, erorile, rapoartele, statisticile cu acord și versiunea minimă.

Lista exactă de ecrane și reguli se scoate la planificare din `src/parts/`. Fiecare bucată are teste Playwright (t1–t59), care servesc drept specificație de comportament.

## Ordinea de lucru (etape lansabile intern)

1. Schelet, temă, navigare și compilare în Actions; `:core` cu formatul stării și testul de compatibilitate cu site-ul; criptarea Familiei cu testul încrucișat.
2. Agenda în citire, apoi adăugarea și editarea; stocarea locală și preluarea datelor.
3. Cont și sincronizare; memento-uri și FCM; widgetul; PIN-ul.
4. Familia; Rezolvă și rezumatele.
5. Timp liber.
6. Planurile, codurile, recomandările și legăturile cu panoul.
7. Mai mult, textele legale, engleza și accesibilitatea; In-App Updates.
8. Testare închisă (Alpha) cu testerii, apoi înlocuirea în producție.

## Decise de utilizator (16 decembrie)

- **În timpul rescrierii, aplicația de acum primește doar reparații**, fără funcții noi.
- **Lansarea publică se face cu varianta de acum**, imediat ce Google Play permite (12 testeri, 14 zile). Varianta Kotlin vine apoi ca actualizare.
- **Verificarea Cloudflare se reia după lansarea variantei Kotlin.** Reparația de diagnostic stă pe ramura `captcha-diag`, nepublicată.

## Deciziile mele, de verificat de utilizator

- Biblioteca Supabase e `supabase-kt`, cu versiune fixă.
- `minSdk` rămâne cel de acum (24, Android 7), ca să nu pierdem telefoane mai vechi.
- Aspectul rămâne identic, iar comportamentele sunt ale Android (Înapoi, temă, text, TalkBack).
- Codul stă în același depozit, în `android/`.
- Preluarea datelor: **aprobat de utilizator pe 16 decembrie** să se facă direct, din memoria WebView a aplicației vechi (același pachet, același dosar de date), fără versiunea-punte; proba pe emulator din planul 2a o confirmă, altfel se revine la versiunea-punte.

## Rămâne pentru constructor

Structura internă a ecranelor, alegerea între DataStore și fișier criptat, biblioteca de navigare, formatul capturilor de test și împărțirea pe sarcini.
