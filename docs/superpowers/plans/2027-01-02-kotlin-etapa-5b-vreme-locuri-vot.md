# LaTimp Kotlin, etapa 5b: vremea, Lângă mine, votul — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Timp liber arată vremea de acum și de weekend, locurile din apropiere și votul cu prietenii, ca pe site.

**Architecture:** `Weather`, `Near` și `Poll` în `:core` (praguri, împărțirea pe zile, filtre, validări, cu oracol din site). În `:app`, `free/` primește trei bucăți de ecran, iar cererile trec prin `Supa` (funcțiile `wx_*`, `near_*`, `open_poll`, `find_poll`, `vote_poll`). Vremea și locurile stau într-un fișier propriu, în afara agendei, și nu se sincronizează.

**Tech Stack:** cel din 5a. Nicio bibliotecă nouă (`LocationManagerCompat` e în `core-ktx`). **O permisiune nouă: `ACCESS_COARSE_LOCATION`.**

**Spec:** `docs/superpowers/specs/2026-12-16-kotlin-native-android-design.md`, punctul 7. **Inventarul:** `docs/superpowers/plans/2027-01-01-kotlin-etapa-5-inventar.md`, secțiunile 1.0, 1.1 (punctul 2), 1.4, 1.5, 2, 3, 5, 8.

## Global Constraints

- **Rămân toate constrângerile din etapele 1–5a.** `src/parts` nu se schimbă, serverul nu se schimbă, nimic nu se publică.
- **Locația:** doar aproximativă, cerută numai după o apăsare pe un buton care spune la ce folosește; niciodată în fundal. Se rotunjește pe telefon înainte de trimitere: 0,1° pentru vreme, 0,01° pentru locuri. Nu intră în agendă, în jurnal, în cont sau în vreun link. Ștergerea datelor și „Nu acum” o șterg și de pe telefon.
- **Locurile vin doar prin serverul nostru** (`near_start`, `near_poll`), nu direct de la Photon: astfel adresa telefonului nu ajunge la un terț. Abatere de la site, de spus. `shortcut:` limita serverului e de 200 de zone noi pe oră; drumul direct se adaugă dacă se atinge.
- Stările serverului: `ok|wait|busy|fail|none|bad`, citite la 1,5 s, cel mult 12 ori la vreme și 14 la locuri, doar cât ecranul e vizibil. Orice altceva înseamnă cardul „încearcă din nou”. Copia ține o oră la vreme, 7 zile la locuri; copia veche se arată cu ora ei când nu e internet.
- **Distanțele se rotunjesc** la ce știe o locație aproximativă: „sub 1 km”, „≈ 2 km”; ordinea rămâne. Sursele se scriu vizibil: MET Norway, © OpenStreetMap.
- **Votul** cere cont; 2–4 variante de 80 de caractere, cel mult 6 ore de câte 20; numele, cel mult 20. Linkul e al paginii publice `vot.html?c=COD`. Cine vede numele: doar cel care a deschis votul (textul corect din inventar 8.8). Dacă închiderea nu reușește pe server, votul rămâne deschis în aplicație și se spune.
- Codul din link sau scris de mână e text nesigur: doar `[A-HJ-NP-Z2-9]{8}`.

- **Din verificarea finală a etapei 5a:** vremea automată nu se scrie în `text.ask` (rămâne `wx = null` cât omul nu alege; cererea efectivă se face doar pentru `Leisure.ideas`; weekendul primește o copie cu vremea de sâmbătă). „Salvează” la un loc nu comută, ca `nearSave`. Textul scris în foile votului intră în `form` din `Shell`, iar foile stau sub `!LocalLocked`. Argumentele lui `FreeActs` se scriu cu nume.

## Review Focus

1. **Refuz:** o dată, definitiv („nu mai întreba”), locația oprită din telefon, locație veche de ieri, niciuna în 15 s. Fiecare are un text care spune ce e de făcut și un buton care merge. Test în Task 1.
2. **Alegerea omului la vreme** nu e înlocuită de vremea automată, nici la redesenare; weekendul ia vremea de sâmbătă. Test în Task 1.
3. **Ecran părăsit în timpul citirii**, blocare, ieșire din cont, schimbarea contului: nicio cerere după, niciun vot al altui cont. Test în Task 1 și 3.
4. **Răspuns stricat de la server** (zile lipsă, `null`, nume foarte lungi, 40 de locuri): ecranul nu cade. Test în Task 2.
5. **Votul:** egalitate, zero voturi, același om votează din nou, votul propriu, cod greșit, prea multe încercări, vot închis de altcineva pe alt telefon. Test în Task 3.

---

### Task 1: Vremea

**Files:** Create: `core/.../Weather.kt`, `app/.../free/Place.kt` (permisiunea și locația), `free/WeatherCard.kt`. Modify: `AndroidManifest.xml`, `cloud/Supa.kt` doar dacă lipsește un apel de funcție, `data/LegacyImport.kt` (`latimp.wx`: pornit și „Nu acum”), `android/tools/fake-supabase.mjs`, `web-fixtures.mjs`, șirurile. Test: `WeatherTest.kt` (core), `app/.../free/WeatherTest.kt`.

- [ ] **Step 1: Testele care pică:** `daysMatchWebOracle`, `filterFromForecastMatchesWeb`, `damagedForecastIsHidden`, `asksOnlyAfterTap`, `refusedOnceCanAskAgain`, `refusedForeverOpensSettings`, `locationOffSaysSo`, `noFixInTime`, `roundedBeforeSending`, `cachedForAnHour`, `oldCopyOffline`, `personsChoiceWins`, `weekendUsesSaturday`, `stopsWhenLeft`, `notNowRemembered`, `oldAppChoiceImported`, `wipeRemovesPlace`, `nothingInLogOrAccount`, `englishTexts`
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin: vremea în Timp liber"`

### Task 2: Lângă mine

**Files:** Create: `core/.../Near.kt`, `app/.../free/NearView.kt`. Modify: `free/FreeScreen.kt` (segmentul), meniul filei, serverul fals, șirurile. Test: `NearTest.kt` în ambele.

- [ ] **Step 1: Testele care pică:** `filtersMatchWebOracle`, `distancesAreCoarse`, `segmentAndMenu`, `listAfterPermission`, `waitThenOk`, `busyAndFailCanRetry`, `cachedForAWeek`, `emptyAreaSaysSo`, `damagedItemsSkipped`, `mapOpensPlace`, `sameKmFromWeather`, `sourceShown`, `stopsWhenLeft`, `hiddenWhileLocked`, `englishTexts`
- [ ] **Step 2–4 · Step 5: Commit:** `git commit -m "Kotlin: Lângă mine"`

### Task 3: Votul

**Files:** Create: `core/.../Poll.kt`, `app/.../free/PollCard.kt`, `free/PollSheets.kt`. Modify: `free/SavedView.kt`, legătura cu contul, serverul fals, șirurile. Test: `PollTest.kt` în ambele.

- [ ] **Step 1: Testele care pică:** `winnerMatchesWebOracle`, `codeIsStrict`, `needsAccount`, `createFromSaved`, `shareSendsLink`, `resultsRefreshOnlyWhileVisible`, `joinByCodeAndVote`, `ownPollRefused`, `tooManyTriesSaysSo`, `winnerGoesToAgenda`, `endFailureKeepsPoll`, `closedElsewhere`, `otherAccountSeesNothing`, `doubleTapOpensOnePoll`, `howWasIt`, `hiddenWhileLocked`, `englishTexts`
- [ ] **Step 2–4 · Step 5: Commit:** `git commit -m "Kotlin: votul cu prietenii"`

### Task 4: Proba pe emulator

Un job `5b`: permisiune dată, refuzată, refuzată definitiv, locația oprită; locația emulatorului pusă prin `geo fix`; serverul fals vede doar coordonate rotunjite; vremea și locurile rămân după repornire și fără internet; vot deschis, votat de al doilea cont și de un oaspete, închis; PIN; zi, noapte, engleză, 320 dp, 200%.

- [ ] **Step 1: Pașii și rularea · Step 2: Proba completă e verde · Step 3: Commit**

## De făcut înainte de lansarea Kotlin

Formularul „Data safety” din Play Console și pagina de confidențialitate trebuie să pomenească locația aproximativă (cere OK la publicare). Probă pe telefon real și cu serverul adevărat.
