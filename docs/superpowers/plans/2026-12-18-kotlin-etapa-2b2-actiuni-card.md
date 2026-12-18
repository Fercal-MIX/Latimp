# LaTimp Kotlin, etapa 2b2: acțiunile de pe card și foaia completă — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Cardurile din aplicația Kotlin au acțiunile site-ului: butonul principal („Gata”, „Am plătit”, „Am reînnoit”, „Detalii”, „Rezolvă”) și meniul „⋯” („Amână”, „Editează” și restul). Foaia „Termen nou / Editează” primește câmpurile care lipseau: moneda, perioada de probă, categoria, lista de furnizori, calculul ITP și restul câmpurilor ascunse în 2b1. Toate respectă aceleași reguli ca site-ul pentru un utilizator gratuit.

**Architecture:** Regulile noi intră în `:core`, verificate cu oracol din JavaScript-ul site-ului, ca în 2a și 2b1:
- `renew` cu suprascrierile lui;
- „Amână” inteligent (`snzOpts`/`snzSet`, cu obiceiul `habit`);
- `itpCalc`;
- cursul valutar (`fxRate`/`fxApply`).

`AppState` primește `update { f(current) }` pentru acțiunile cu o atingere. Ecranele (foaia „Amână”, foaia „Rezolvă”, foaia „Detalii”) sunt Compose.

**Tech Stack:** cel din 2b1. Fără biblioteci noi.

**Spec:** `docs/superpowers/specs/2026-12-16-kotlin-native-android-design.md`. Predecesor: `docs/superpowers/plans/2026-12-16-kotlin-etapa-2b1-adaugare-editare.md` (gata, `95006ce`). Urmează **2c** (căutare, calendar, filtre, insula).

## Global Constraints

- Toate constrângerile din etapele 1, 2a și 2b1 rămân în vigoare:
  - applicationId și `minSdk` 24 / `targetSdk` 36;
  - versiuni fixate exact, fără secrete;
  - paleta din `q1.html`, greutăți 800/700/400, fontul Jakarta;
  - texte ro din `src/parts/*.html` și en din `i18n-en.js`, copiate exact;
  - `today` (și, unde e nevoie, ora) ca parametru în `:core`;
  - un singur drum de scriere (`AppState`), fără nicio scriere cât timp preluarea e în curs;
  - compilare doar în GitHub Actions pe ramura `kotlin`.
- **Ultima definiție câștigă:** se ia ordinea din `src/build.sh` și se portează ultima definiție sau suprascriere.
- **Utilizator gratuit:** orice funcție pe care site-ul o ascunde sau o blochează pentru un utilizator gratuit nu apare în 2b2, cu un comentariu `shortcut:` pentru etapa 6. Cazurile sunt `can("…")` fals, `gate("…")` sau `fHid`. Exemplu: completarea din text (`qaBox`) cere `can("quick_add")`, deci nu apare. Excepție, ca în 2b1: limitele `FREE_*` și `gate("cat_extra")` rămân deschise.
- **Acțiuni cu o atingere:** „Gata”, „Am plătit”, „Amână” și bifele din „Rezolvă” scriu prin `AppState.update { current -> … }`. Funcția primește starea curentă din memorie, nu o copie din compoziție, ca o scriere concurentă să nu se piardă. O a doua atingere rapidă pe același buton nu aplică acțiunea de două ori.
- **Cursul valutar** vine din copia salvată a site-ului:
  1. întâi cheia `latimp.fx` din `legacy-localstorage.json`;
  2. apoi `RL().fx`;
  3. dacă nu există niciuna, prețul în lei nu se recalculează.

  Cursul nu se descarcă de pe server, pentru că legătura cu serverul vine la etapa 3. Locul are comentariu `shortcut:`.
- **Configurația de la distanță** (`RL()`: pragurile ITP, cursul de rezervă) folosește valorile implicite din codul site-ului, peste care se pune copia salvată (`latimp.rl` sau cheia folosită de site), dacă există.
- „Idei de cadou” (Timp liber, etapa 5) și orice acțiune care cere cont sau server (etapa 3) nu apar pe card în 2b2. Comentariul `shortcut:` spune etapa.

## Review Focus

1. **Două atingeri rapide pe „Am plătit”:** data avansează o singură dată. Test în Task 2: `doubleTapRenewAppliesOnce`.
2. **„Am plătit” imediat după o editare din altă parte** (de exemplu „Amână” pe alt termen): ambele schimbări rămân. Test în Task 2: `renewKeepsConcurrentChange`.
3. **Abonament în euro cu prețul modificat:** se schimbă `pa`, `p` se recalculează ca pe site, iar istoricul `ph` primește o singură intrare corectă. Test în Task 1 (oracol) și Task 5: `foreignPriceEditConverts`.
4. **„Amână” pe un termen de mâine, seara târziu:** opțiunile și data aleasă sunt cele ale site-ului (`snzOpts` cu ora dată). Test în Task 1: `snoozeOptionsMatchWebOracle`.
5. **„Am reînnoit” pe un termen fără repetare** (`rep` 0 la Auto): se deschide editarea, ca pe site, și nu se mută nimic. Test în Task 1: `renewMatchesWebOracle` (cazul acesta) și Task 3.

---

### Task 1: Regulile acțiunilor în `:core`, cu oracol din site

**Files:**
- Modify: `android/tools/web-fixtures.mjs` (scrie și `actions-cases.json`)
- Create: `android/core/src/main/kotlin/ro/latimp/core/Actions.kt`, `android/core/src/main/kotlin/ro/latimp/core/Config.kt`
- Test: `android/core/src/test/kotlin/ro/latimp/core/ActionsTest.kt`

**Interfaces:**
- Produces, în `ro.latimp.core`:
  - `object Config`:
    - `fun rl(cached: JsonObject?): JsonObject` = valorile implicite din `RL()` al site-ului, peste care se pune copia salvată;
    - `fun fxRate(cu: String?, fx: JsonObject?, rl: JsonObject): Double` = `fxRate` din `q8a`.
  - `object Actions`:
    - `sealed interface Renewed { data class Moved(val state: JsonObject, val d: String) : Renewed; data class Removed(val state: JsonObject) : Renewed; object OpenEdit : Renewed }`;
    - `fun renew(state: JsonObject, id: String, today: LocalDate, now: LocalDateTime): Renewed` = lanțul final `renew`: q3c și suprascrierile din q8h, q8i și q9w, inclusiv `habRec`;
    - `fun snoozeOptions(state: JsonObject, id: String, now: LocalDateTime): List<SnoozeOpt>` = `snzOpts` din q9w, unde `data class SnoozeOpt(val label: String, val until: String)`;
    - `fun snooze(state: JsonObject, id: String, opt: SnoozeOpt): JsonObject` = `snzSet`;
    - `fun itpCalc(firstReg: String, today: LocalDate, rl: JsonObject): String` = `itpCalc` din q8a;
    - `fun fxApply(state: JsonObject, fx: JsonObject?, rl: JsonObject): JsonObject` = `fxApply`; dacă nu se schimbă nimic, întoarce aceeași stare.
  - Etichetele butonului principal: `fun primaryAction(x: JsonObject): Primary?` (`DONE[g]`, `actCode` și ce alege `card()`/`cardMore` final), unde `enum class Primary { DONE, PAID, RENEWED, DETAILS, SOLVE }` sau ce cere site-ul.

- [ ] **Step 1: Oracolul.** Mediul fals din 2b1 se extinde: rulează lanțul final `renew`, `snzOpts`, `snzSet`, `habit`, `itpCalc`, `fxRate` și `fxApply`, cu `td()` și ora fixate. Toast-urile se rețin; `render`, `flashCard` și `soft` sunt goale. Scrie `actions-cases.json` cu aceste cazuri:
  - `renew` pentru fiecare grup:
    - `fac` lunar cu `ad`;
    - auto cu `rep` 24 și cu `rep` 0 (→ `OpenEdit`);
    - `per` fără `auto` (→ `Removed`);
    - `per` cu `auto`;
    - `doc` și `casa`;
    - `sub`, cu ce face site-ul pentru el;
  - termen cu `hist` lung (`slice(-20)`) și cu `ss` (pași);
  - `snzOpts` la ore diferite: 08:00, 23:30 și cu termenul mâine, cu și fără obicei în `S.hab`, plus `snzSet` pe fiecare opțiune;
  - `itpCalc` pentru o mașină de 3 ani, una de 12 ani, una de 15 ani și o dată invalidă;
  - `fxApply` cu EUR și USD, fără curs, și cu `p` deja corect.

Run: `node android/tools/web-fixtures.mjs && git status --short android/core/src/test/resources/web/`
Expected: apare `actions-cases.json`; celelalte oracole rămân neschimbate.

- [ ] **Step 2: Testele care pică**: `renewMatchesWebOracle`, `snoozeOptionsMatchWebOracle`, `snoozeMatchesWebOracle`, `itpCalcMatchesWebOracle`, `fxApplyMatchesWebOracle`, `primaryActionMatchesWebOracle`.
- [ ] **Step 3: Run — pică**
- [ ] **Step 4: `Config.kt` și `Actions.kt`**
- [ ] **Step 5: Run — trece** (cu toate testele din etapele anterioare)
- [ ] **Step 6: Commit:** `git commit -m "Kotlin core: renew, Amână, ITP și cursul valutar, cu oracol din site"`

---

### Task 2: `AppState.update` pentru acțiunile cu o atingere

**Files:**
- Modify: `android/app/src/main/kotlin/ro/latimp/app/data/AppState.kt`
- Test: `android/app/src/test/kotlin/ro/latimp/app/data/AppStateUpdateTest.kt`

**Interfaces:**
- Produces: `fun update(f: (JsonObject) -> JsonObject?): JsonObject?`. Aplică `f` pe starea curentă din memorie. `null` înseamnă fără schimbare și fără scriere. Păstrează `check(canWrite)`, ordinea „întâi memoria, apoi discul”, `dirty` și `saveFailed`. `commit` rămâne pentru foaia de editare.

- [ ] **Step 1: Testele care pică:**
  - `doubleTapRenewAppliesOnce`: două `update` cu `Actions.renew` pe același id, cu a doua atingere ignorată în fereastra de 600 ms a butonului (garda e în UI, aici se testează că `update` lucrează pe starea curentă);
  - `renewKeepsConcurrentChange`;
  - `updateBlockedWhileImportPending`;
  - `updateNullDoesNotWrite`.
- [ ] **Step 2: Run — pică** · **Step 3: Implementare** · **Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: AppState.update pentru acțiunile cu o atingere"`

---

### Task 3: Butonul principal și meniul „⋯” de pe card

**Files:**
- Modify: `android/app/src/main/kotlin/ro/latimp/app/agenda/AgendaScreen.kt`, `ui/Shell.kt`, șirurile ro și en
- Test: `android/app/src/test/kotlin/ro/latimp/app/agenda/CardActionsTest.kt`

Ce arată, după referința `android/docs/ref/ref-agenda-zi.png` și `android/docs/ref/2b/30-card-more.png`, plus `card()` final și `cardMore` din `q9y.html`:
- **Primul buton** al cardului stă la vedere: „Gata”, „Am plătit”, „Am reînnoit”, „Detalii” sau „Rezolvă”, după `Actions.primaryAction`.
- **Restul butoanelor** trec în „⋯”, în ordinea site-ului: „Amână”, „Editează” și „Cum anulezi” la abonamente, plus linkurile oficiale (RAR, AIDA) unde le pune site-ul. Linkurile se deschid în browser.
- „Gata”, „Am plătit” și „Am reînnoit” cheamă `AppState.update { Actions.renew(...) }`. După ele apare mesajul site-ului („Următorul termen: …” / „Gata, l-am scos din agendă”), iar cardul primește evidențierea `flashCard` (doar dacă animațiile nu sunt reduse).
- `OpenEdit` deschide foaia de editare.
- Butonul ignoră o a doua atingere timp de 600 ms.
- „Idei de cadou” nu apare (etapa 5, comentariu `shortcut:`).
- Testele de suprapunere din 2b1 (`MoreOverlapTest`) se extind la cardurile cu buton principal și text lung.

- [ ] **Step 1: Testele care pică:**
  - `primaryButtonPerGroup` (Dentist → „Gata”, Netflix → „Detalii” etc., după oracol);
  - `paidAdvancesDateAndShowsSiteMessage`;
  - `perWithoutAutoIsRemovedWithSiteMessage`;
  - `renewWithoutRepOpensEdit`;
  - `moreMenuOrderMatchesSite`;
  - `doubleTapIgnored`;
  - `noOverlapWithPrimaryButton`.
- [ ] **Step 2: Run — pică** · **Step 3: Implementare** · **Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: butonul principal și meniul ⋯ de pe card"`

---

### Task 4: Foile „Amână”, „Rezolvă” și „Detalii”

**Files:**
- Create: `android/app/src/main/kotlin/ro/latimp/app/agenda/SnoozeSheet.kt`, `SolveSheet.kt`, `DetailsSheet.kt`
- Test: `android/app/src/test/kotlin/ro/latimp/app/agenda/ActionSheetsTest.kt`

Ce arată fiecare foaie:
- **„Amână <titlu>”** (referința `android/docs/ref/2b2/41-snooze-netflix.png`): opțiunile din `Actions.snoozeOptions`, fiecare cu data în dreapta, prima evidențiată, plus „Renunță”. Alegerea scrie prin `update`.
- **„Rezolvă”**: foaia `solve` din `q9w.html`, cu pașii (`ss`) bifabili (`rzChk`), procentul (`rzPct`), butonul principal (`DONE[g]` sau „Gata”) și „Amână”.
- **„Detalii”**: foaia pe care o deschide butonul „Detalii” al abonamentelor (`openItem` final din `q8b`/`q9*`). Conține:
  - prețul, cu linia valutară `fxLine` dacă există;
  - istoricul de preț (`ph`, eticheta „s-a scumpit cu X lei”, ca `chLine`);
  - istoricul plăților (`hist`), dacă site-ul îl arată;
  - „Cum anulezi” (`cxOpen`, cu pașii `CXG` și linkul furnizorului);
  - „Editează”.

Textele și ordinea vin din site.

- [ ] **Step 1: Testele care pică:**
  - `snoozeSheetListsSiteOptions`;
  - `snoozeWritesThroughUpdate`;
  - `solveChecklistTogglesAndPersists`;
  - `detailsShowsPriceHistory` (un abonament cu `ph` care urcă cu 6 lei → „s-a scumpit cu 6 lei”);
  - `cancelGuideOpensForKnownProvider`.
- [ ] **Step 2: Run — pică** · **Step 3: Implementare** · **Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: foile Amână, Rezolvă și Detalii"`

---

### Task 5: Foaia de editare — moneda, proba, categoria, furnizorii

**Files:**
- Modify: `android/app/src/main/kotlin/ro/latimp/app/edit/EditFields.kt`, `EditSheet.kt`
- Test: `android/app/src/test/kotlin/ro/latimp/app/edit/EditSheetExtrasTest.kt`

**Ce intră în foaie**, după referințele `android/docs/ref/2b2/45-currency.png`, `46-trial.png` și `android/docs/ref/2b/10-add-sub.png`, cu sursele `subExtra`, `svcBox`, `svcPick` și `SVC` din `q8a` și `cat` din `q8j`:
- **Moneda** (`f_cu`, valorile `CUR`):
  - La altă monedă decât leul, câmpul de preț devine „Preț (<moneda>)” și editează `pa`.
  - `p` se calculează ca în `grab`: `round(pa*fxRate)`, cu precizia site-ului.
  - Apare nota `fxLine` cu „Prețul în lei se actualizează după curs.”.
  - Câmpul doar-citire pus în 2b1 ca soluție temporară dispare.
- **„E în perioada de probă gratuită”** (`tr`), cu „Proba se termină la” și nota site-ului. Validarea „Alege data la care se termină proba” vine din `ItemRules` (2b1).
- **„Categorie”** (`cat`, lista din `q8j`).
- **„Sau alege din listă”:** furnizorii pentru `sub` și `fac`, câte 6, apoi „Toate (N)”. Fiecare are inițiala pe fundalul lui de culoare (`s[2]`), ca pe site. `svcPick` completează grupul, tipul, numele și restul câmpurilor ca pe site și afișează mesajul lui. Rândul de abonamente rapide (Netflix, Spotify, …) intră doar dacă site-ul îl arată unui utilizator gratuit.

**Ce rămâne aplicat:** fiecare element verifică `can()`/`gate()` în site, iar ce e ascuns unui utilizator gratuit nu apare (Global Constraints).

- [ ] **Step 1: Testele care pică:**
  - `foreignPriceEditConverts`: editează `pa` la un termen EUR; verifică `p` după curs și o singură intrare nouă în `ph`, comparate cu `ItemRules.save` pe draftul construit ca `grab`;
  - `noRateKeepsLeiPrice`;
  - `trialToggleShowsEndDate`;
  - `categorySaved`;
  - `providerPickFillsDraftLikeSite`;
  - `showAllProviders`.
- [ ] **Step 2: Run — pică** · **Step 3: Implementare** · **Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: moneda, proba, categoria și furnizorii în foaia de editare"`

---

### Task 6: Foaia de editare — ITP și câmpurile rămase

**Files:**
- Modify: `EditFields.kt`, `EditSheet.kt`
- Test: `android/app/src/test/kotlin/ro/latimp/app/edit/EditSheetAutoTest.kt`

**Ce intră în foaie**, după referințele `android/docs/ref/2b2/47-auto-itp.png` și `android/docs/ref/2b/11-add-auto-bottom.png`:
- **„Prima înmatriculare (opțional)”** și butonul „Calculează data ITP” (`itpGo`):
  - Data se calculează cu `Actions.itpCalc`.
  - `rep` se pune după vârsta mașinii.
  - `car.fr` se salvează pe mașină, ca pe site.
  - Apare mesajul „Data calculată: …”.
  - Dacă lipsește data, apare „Alege data primei înmatriculări”.
- **Câmpurile ascunse în 2b1** (raportul sarcinii 2 din 2b1), fiecare doar dacă site-ul îl arată unui utilizator gratuit:
  - notițele TIP;
  - lista de onomastici;
  - „buletin vechi”;
  - durata rovinietei și norma Euro;
  - linkurile oficiale din foaie.

- [ ] **Step 1: Testele care pică:**
  - `itpCalcFillsDateAndRep`;
  - `itpWithoutDateShowsSiteMessage`;
  - `firstRegSavedOnCar`;
  - câte un test de afișare pentru fiecare câmp adăugat.
- [ ] **Step 2: Run — pică** · **Step 3: Implementare** · **Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: calculul ITP și câmpurile rămase în foaia de editare"`

---

### Task 7: Proba pe emulator și capturi

**Files:**
- Modify: `.github/android-shots.sh`, `android/tools/ui.mjs`

După proba din 2b1, jobul `shots` mai face:
1. Pe Dentist apasă „Gata”, apoi verifică pe disc că termenul a fost scos.
2. Pe ITP Dacia apasă „Am reînnoit” (din „⋯” sau ca buton principal, după site), apoi verifică pe disc că data a avansat cu `rep` luni.
3. Pe Netflix apasă „⋯” → „Amână” → prima opțiune, apoi verifică pe disc cheia scrisă de `snzSet`.
4. Deschide editarea unui abonament, alege „EUR”, scrie un preț, salvează, apoi verifică pe disc că `cu`, `pa` și `p` sunt ca pe site.

Fiecare verificare e strictă, cu `node` pe `files/buzunar.v2.json`. Capturile `card-actions.png`, `snooze.png`, `details.png`, `currency.png` și `itp.png` se pun pe `kotlin-shots`.

- [ ] **Step 1: Pașii și rularea** `gh workflow run android-native.yml --ref kotlin -f shots=true`
- [ ] **Step 2: Verificare.** Pasul e verde, iar capturile sunt aduse și comparate cu `android/docs/ref/2b2/*.png`. Diferențele rămase se trec în raport.
- [ ] **Step 3: Commit:** `git commit -m "Kotlin CI: proba acțiunilor de pe card pe emulator"`

---

## După 2b2
- Capturile se trimit utilizatorului.
- Se scrie planul 2c: căutare, calendar, filtre, insula de sus, butonul „+” care alunecă (există deja), bara de jos plutitoare și fundalul estompat al meniurilor.
