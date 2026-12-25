# LaTimp Kotlin, etapa 3c: widgetul, codul PIN și „Partajează → LaTimp” — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** aplicația Kotlin are widgetul de pe ecranul principal, blocarea cu PIN (și cu amprenta sau fața) și primește texte din alte aplicații, ca aplicația de acum; cine le folosea le regăsește după actualizare.

**Architecture:**
- Citirea mesajelor (`ltParse`) e o funcție pură în `:core`, cu oracol din site.
- Widgetul păstrează numele componentei și datele din aplicația veche (`ro.latimp.app.LtWidget`, preferințele `latimp_widget`), ca widgeturile deja puse pe ecran să rămână acolo și să meargă și înainte de prima deschidere.
- Starea blocării stă în `AppCore` (blocat până la un PIN corect, oricine ar fi pornit procesul, și o alarmă cu ore înainte). Ecranul blocat e o fereastră proprie, pe tot ecranul, deschisă ultima: foile, meniurile și calendarul sunt ferestre separate peste `Shell`, deci un strat în `Shell` ar sta sub ele. Bannerul, insula, atingerea unei notificări și textul partajat așteaptă deblocarea.

**Tech Stack:** cel din 3b. Nicio bibliotecă nouă: PBKDF2 din `javax.crypto`, `android.hardware.biometrics.BiometricPrompt` (Android 9+), `RemoteViews` cu layoutul existent.

**Spec:** `docs/superpowers/specs/2026-12-16-kotlin-native-android-design.md`, punctele 5, 6 și 10. Predecesor: `docs/superpowers/plans/2026-12-22-kotlin-etapa-3b-mementouri.md`. Urmează etapa 4.

## Global Constraints

- **Rămân în vigoare toate constrângerile din etapele 1–3b** (`AppState` singurul drum de scriere; nimic scris cât timp preluarea e în curs; fundalul nu mută datele; fără secrete în jurnal, inclusiv PIN-ul, amprenta lui și textul partajat; texte ro din `src/parts`, en din `i18n-en.js`; ținte ≥ 48 dp; temă de zi și de noapte; TalkBack).
- **Site-ul publicat e modelul:** `q9x.html` (mesaje, partajare, widget), `q5c.html:130-214` și `:245-262` (PIN), `q7y.html:89-116` (amprentă sau față), `mobile/native/LtWidget.java` cu resursele lui. Ultima definiție câștigă.
- **PIN-ul rămâne doar pe telefon.** Nu intră în starea sincronizată, în copii sau în jurnal.
- **Ce nu se poate citi înseamnă blocat**, niciodată „fără PIN”.
- **Notificările arată titlurile și cu PIN pornit**, ca în aplicația de acum (cele trimise de server nu se pot ascunde de pe telefon). Widgetul le ascunde.
- **Sincronizarea din fundal continuă cu aplicația blocată**; nu se arată nimic înainte de deblocare.
- **Textul partajat nu pleacă de pe telefon** și nu se salvează până când utilizatorul nu apasă „Salvează”.
- Funcțiile Control (`pin_lock`, limita de termene, `cat_extra`) sunt deschise acum tuturor de lansarea gratuită; comentariu `shortcut:` că `can()` vine la etapa 6.

## Review Focus

1. **Cine avea PIN în aplicația veche nu trebuie să rămână fără el, nici blocat afară:** `latimp.lock` și `latimp.lkf` se preiau, iar același PIN deblochează. Cât timp preluarea nu s-a terminat sau a eșuat, agenda nu se vede. Test în Task 4.
2. **Ocolirea blocării:** ecranul de aplicații recente, atingerea unei notificări, textul partajat, rotirea, butonul Înapoi, o foaie, un meniu sau un calendar deschis dinainte, TalkBack, ceasul dat înainte ca să treacă pauza dintre încercări. Test în Task 4 și Task 6.
3. **„Șterge datele de pe telefon” nu are voie să lase copia veche să se preia din nou** la următoarea pornire. Test în Task 5.
4. **Widgeturile puse deja pe ecran** merg după actualizare, fără să deschizi aplicația, și nu arată titluri dacă PIN-ul e pornit. Test în Task 3 și Task 6.
5. **Text partajat neașteptat:** gol, uriaș, fără dată, cu două date, cu diacritice cu sedilă sau virgulă, din altă limbă; partajat de două ori la rând; partajat cu un formular deschis (ce era scris nu se pierde). Test în Task 1 și Task 2.

---

### Task 1: Rotirea, apoi citirea mesajelor în `:core`, cu oracol

**Files:** Modify: `AndroidManifest.xml` și `MainActivity.kt` (`android:configChanges`), `android/tools/web-fixtures.mjs` (`inbox-cases.json`), filtrul de căi din `android-native.yml` (`q9x`, `q7y`, `mobile/native`). Create: `android/core/src/main/kotlin/ro/latimp/core/Inbox.kt`. Test: `core/src/test/kotlin/ro/latimp/core/InboxTest.kt`.

**Interfaces — Produces:** `object Inbox { fun parse(raw: String, today: LocalDate): JsonObject }` — `ltParse` cu `ltDate`, `ltAmount`, `LKW`, `LSUB`: câmpurile `g`, `t`, `n`, `d`, `p`, `rep`, `note` și, după caz, `e`, `c`, `auto`.

**Întâi, ca un commit separat:** `configChanges` pentru rotire, dimensiune, ecran împărțit, tastatură și temă, ca un formular deschis să nu piardă ce era scris (testul `rotationKeepsTypedForm`). Limba și mărimea textului rămân afară, pentru că unele texte sunt ținute minte pe activitate. La schimbarea temei, pictogramele barelor sistemului se pun din nou.

În JavaScript, `\b` și `\w` țin doar de literele ASCII; în Java și pe Android țin și de diacritice. Se reproduc cu `[A-Za-z0-9_]` explicit, altfel „apă” sau „chirie” dau alt rezultat. Textul e ostil: nicio expresie nu are voie să dureze (maximum 4000 de caractere, test de timp).

- [ ] **Step 1: Oracolul:** facturi, abonamente, RCA, ITP, rovinietă, acte, zile de naștere, analize; sume cu punct, virgulă și spațiu; date cu punct, liniuță, bară, ISO și cu luna scrisă; fără an la final de an; 29 februarie; linkuri; ro și en; text gol; diacritice în toate formele.
- [ ] **Step 2: Testele care pică · Step 3: Run — pică · Step 4: Implementare · Step 5: Run — trece**
- [ ] **Step 6: Commit:** `git commit -m "Kotlin core: citirea mesajelor partajate, cu oracol"`

---

### Task 2: „Partajează → LaTimp” și „Din mesaj sau e-mail”

**Files:** Create: `android/app/src/main/kotlin/ro/latimp/app/inbox/InboxSheet.kt`, `android/docs/ref/3c/`. Modify: `AndroidManifest.xml` (`ACTION_SEND`, `text/plain`), `MainActivity.kt`, `ui/Shell.kt`, meniul „+”, șirurile ro și en.

Foaia `inboxDraw`: textul, ce s-a înțeles din el, „Salvează” (oprit fără dată), „Modifică” (deschide formularul completat), „Renunță”. După salvare: Agenda, cardul nou evidențiat, mesajul „Am adăugat …”. Textul primit: subiectul și corpul, tăiate la 4000 de caractere, ca `LtNative.handle`. Aplicația e `singleTask`: textul vine în `onCreate` sau în `onNewIntent` și se deschide o singură dată, și după rotire sau repornire din recente. Un formular deschis cu ceva scris nu se pierde: foaia mesajului așteaptă închiderea lui, iar insula spune asta. Textul stă în `ViewModel`, nu în `rememberSaveable` (altfel ajunge la sistem), iar foaia nouă intră în `writing` din `Shell`, ca o notificare atinsă să n-o înlocuiască.

- [ ] **Step 1: Capturile de pe site** (`ref3c.py`): foaia goală, cu factură, fără dată, noaptea.
- [ ] **Step 2: Testele care pică:** `sharedTextOpensOnce`, `subjectAndBodyAreJoined`, `emptyShareIsIgnored`, `noDateDisablesSave`, `saveAddsOneItemAndHighlights`, `editOpensPrefilledForm`, `shareWaitsForOpenForm`, `shareWaitsForImport`, `menuOpensEmptySheet`, `sharedTextIsNotKept`.
- [ ] **Step 3: Run — pică · Step 4: Implementare · Step 5: Run — trece**
- [ ] **Step 6: Commit:** `git commit -m "Kotlin app: termen din mesaj sau din Partajează"`

---

### Task 3: Widgetul

**Files:** Create: `android/app/src/main/kotlin/ro/latimp/app/LtWidget.kt` (același nume de componentă), resursele din `mobile/native/res` (layout, xml, drawable). Modify: `AndroidManifest.xml`, `LatimpApp.kt` (scrierea datelor la schimbarea stării).

**Interfaces — Produces:** `class LtWidget : AppWidgetProvider`; `fun widgetData(state: JsonObject, today: LocalDate, hidden: Boolean, …): JsonObject` cu aceeași formă ca în `q9x` (`lang`, `items: [{t, d, l}]`, cel mult 8), testabilă fără Android.

- Datele stau în preferințele `latimp_widget`, cheia `data`, ca înainte: după actualizare, widgetul merge cu datele vechi până la prima deschidere.
- Se rescriu la 0,8 s după orice schimbare a stării, și la termenele venite din cont, la pornirea sau oprirea PIN-ului (0,3 s) și la ștergerea datelor.
- Cu PIN pornit: „Termen” în loc de titluri.
- `d` rămâne miezul nopții locale în milisecunde, iar zilele se rotunjesc ca în widgetul vechi: așa ies corect și la schimbarea orei, și după mutarea în alt fus.
- Din fundal, datele se fac din `Agenda.roll` în memorie, altfel un abonament reînnoit dispare din widget. Cât timp starea blocării nu se știe, titlurile sunt ascunse. Widgetul citește doar preferințele, fără `core`.
- `updatePeriodMillis` se scoate (48 de treziri pe zi); textul se schimbă la date noi și la miezul nopții, cu o alarmă care nu trezește telefonul, reașezată la repornire, la schimbarea orei și la actualizare.

- [ ] **Step 1: Testele care pică:** `widgetKeepsComponentName`, `oldDataIsShownBeforeImport`, `nextFourFutureItems`, `titlesHiddenWithPin`, `adoptedItemsReachWidget`, `emptyAgendaText`, `dayCountAcrossClockChangeAndZone`, `renewedSubscriptionStays`, `midnightUpdatesText`, `corruptDataShowsEmptyText`, `englishTexts`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: widgetul, cu datele și locul celui vechi"`

---

### Task 4: Blocarea cu PIN

**Files:** Create: `android/app/src/main/kotlin/ro/latimp/app/lock/Lock.kt` (datele și regulile), `lock/LockScreen.kt`. Modify: `data/LegacyImport.kt` (`latimp.lock`, `latimp.lkf`), `ui/Shell.kt` (stratul de blocare, rândurile „Securitate”), `MainActivity.kt`, șirurile ro și en.

**Interfaces — Produces:** `class Lock(store, clock)` cu `val on: StateFlow<Boolean>`, `suspend fun check(pin: String): Result` (`Ok`, `Wrong`, `Wait(seconds)`), `suspend fun set(pin: String)`, `fun clear()`, `var bio: Boolean`, `var after: Int` (0, 1 sau 5 minute), `fun shouldLock(): Boolean`.

- Preluarea se face în `AppCore.start`, înainte ca `ready` să întoarcă `true`: `latimp.lock` (cu întârzierea `t`) și `latimp.lkf`, al cărui ceas de perete devine timp rămas. Apoi ambele ies din `legacy-localstorage.json`: un PIN de 4 cifre se află repede din amprenta lui. Tiparul din `takeOver` (citire eșuată = mergem mai departe) nu se copiază aici.
- Bannerul (`remCheck`) scrie `nl`: blocarea intră în cheile efectului lui, ca să nu fie consumat nevăzut.
- Aceeași amprentă ca pe site: PBKDF2-HMAC-SHA256, 150 000 de iterații, sarea ca text hexazecimal. `PBKDF2WithHmacSHA256` lipsește sub Android 8, deci se calculează cu `Mac`, pe un fir din fundal.
- După 5 greșeli: 30 s, apoi se dublează până la o oră; rezistă la repornirea aplicației. Pauza se măsoară cu ceasul care nu poate fi mutat de utilizator; după repornirea telefonului începe din nou.
- Se blochează la pornirea procesului și la revenire, după timpul ales. Rotirea nu blochează.
- Formularul deschis rămâne dedesubt și revine după deblocare (site-ul îl închide). Meniurile și dialogurile se închid.
- Cu PIN pornit, conținutul nu apare în lista de aplicații recente (Android 13+).
- Cheile fizice 0–9 și ștergere merg, ca pe site. Înapoi din ecranul blocat iese din aplicație.

- [ ] **Step 1: Capturile de pe site:** blocat, PIN greșit, pauză, alegerea PIN-ului, rândurile din „Securitate”, noaptea.
- [ ] **Step 2: Testele care pică:** `oldPinStillUnlocks`, `unreadableOldLockMeansLocked`, `alarmStartedProcessIsLocked`, `lockCoversOpenFormAndDatePicker`, `oldLockLeavesTheCopy`, `importPendingShowsNoAgenda`, `wrongPinFiveTimesWaits`, `waitSurvivesRestartAndClockChange`, `setTwiceMustMatch`, `changeAndTurnOff`, `locksAfterChosenTime`, `rotationDoesNotLock`, `tapAndShareWaitForUnlock`, `bannerWaitsForUnlock`, `openFormSurvivesLock`, `menusCloseOnLock`, `lockedContentHiddenFromTalkBack`, `pinNeverInStateOrLog`.
- [ ] **Step 3: Run — pică · Step 4: Implementare · Step 5: Run — trece**
- [ ] **Step 6: Commit:** `git commit -m "Kotlin app: blocarea cu PIN, preluată din aplicația veche"`

---

### Task 5: Amprenta sau fața, PIN uitat, ștergerea datelor

**Files:** Modify: `lock/Lock.kt`, `lock/LockScreen.kt`, `cloud/Supa.kt` (verificarea codului fără să înlocuiască sesiunea până nu se știe al cui e; codul cerut cu `create_user = false`), `LatimpApp.kt` (ștergerea), `AndroidManifest.xml` (`USE_BIOMETRIC`, plus lista din testul `manifestIsWhatWeExpect`).

- **Amprenta sau fața** pe Android 9+, dacă telefonul are una înregistrată; altfel rândul spune că nu e disponibilă. Pornirea cere o verificare reușită. Trei refuzuri sau renunțarea duc la PIN. În aplicația veche rândul nu mergea în WebView, deci preferința veche nu se preia.
- **PIN uitat, cu cont:** cod pe e-mailul contului (adresa pe jumătate ascunsă), verificat pentru același utilizator, apoi PIN-ul se șterge. Funcționează cu sesiunea curentă și cu una expirată; nu arată nimic din agendă înainte de deblocare.
- **PIN uitat, fără cont:** „Șterge datele de pe telefon”, cu a doua apăsare. Se golește întâi widgetul, apoi `ActivityManager.clearApplicationUserData()`: un singur apel, fără fișiere uitate, fără ca preluarea să aducă datele înapoi. Închide aplicația, iar permisiunea de notificări se cere din nou. Înainte se spune că aplicația se închide.

- [ ] **Step 1: Testele care pică:** `bioUnlocks`, `bioCancelFallsBackToPin`, `bioUnavailableIsExplained`, `resetCodeClearsPin`, `resetCodeOfOtherUserIsRefused`, `resetOfflineIsExplained`, `resetCooldown`, `wipeNeedsSecondPress`, `wipeEmptiesWidgetThenClearsData` (golirea completă, alarmele și lipsa unei noi preluări se dovedesc pe emulator).
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: deblocare cu amprenta, resetarea PIN-ului și ștergerea datelor"`

---

### Task 6: Proba pe emulator

**Files:** Create: scriptul probei 3c, ca job separat (cel din 3b are deja 30 din 45 de minute). Modify: `android/tools/seed-webview.mjs`, `android-native.yml`.

- Jobul din 3b rămâne neschimbat și verde. Bucățile comune (pornirea emulatorului, `ui`, `shot`, poarta logcat) se împart, nu se copiază. Pașii noi:
  1. Datele vechi au PIN; după actualizare aplicația cere PIN-ul, unul greșit e refuzat, cel vechi deblochează.
  2. Atingerea unei notificări și `am start` cu un text partajat, cu aplicația blocată: nimic din agendă nu se vede până la PIN; apoi se deschide ce trebuia.
  3. Text partajat → foaia cu suma și data corecte → „Salvează” → cardul în Agendă.
  4. Widgetul: datele vechi înainte de prima deschidere, apoi cele noi; „Termen” cu PIN pornit.
  5. Amprenta emulatorului (`emu finger touch`).
  6. „Șterge datele de pe telefon”: aplicația pornește goală, fără PIN, fără alarme, fără date vechi preluate din nou, cu widgetul gol.
  7. Capturi zi și noapte.

- Din verificarea finală a etapei 3b, în `.github/android-shots.sh`: `closed` înainte de atingerea memento-ului vechi din 2a (pornire la rece, cu preluarea încă de făcut); verificarea „nu mai vine după deschidere” făcută cu un termen care chiar ar putea veni din nou, nu cu „Buletin” (amânat); `search` scrie un rând la fiecare reîncercare.

- [ ] **Step 1: Pașii și rularea · Step 2: Jobul e verde, capturile comparate cu `android/docs/ref/3c/`**
- [ ] **Step 3: Commit:** `git commit -m "Kotlin CI: proba widgetului, a PIN-ului și a partajării"`

---

## După 3c
- Etapa 3 e încheiată. Urmează etapa 4 (Familia, Rezolvă și rezumatele; Agenda completă: acasă, mașini, ghiduri, „Săptămâna ta” și celelalte secțiuni din spec).
