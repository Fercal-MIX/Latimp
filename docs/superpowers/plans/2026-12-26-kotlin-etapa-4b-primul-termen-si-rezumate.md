# LaTimp Kotlin, etapa 4b: primul termen, evenimente de viață, pași, rezumate — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** cine deschide aplicația Kotlin fără niciun termen e dus pas cu pas până la primul, iar cine o folosește deja are propunerile după profil, „Eveniment de viață”, pașii și istoricul pe termen, „Săptămâna ta” și „Anul tău”.

**Architecture:**
- Rezolvă, reînnoirea, „Pregătește” și Amână există din 2b2; recapitularea lunară, istoricul notificărilor și pauza, din 3b. Aici vine restul punctului 4 din spec și ecranul gol cerut de utilizator pe 25 decembrie.
- Regulile stau în `:core` (`LifeEvents`, `Profile`, `Steps`, `Recap`), funcții pure cu oracol din site. Ecranele sunt foi `LtSheet` și carduri în Agendă; scrierea trece prin `AppState.update`.

**Tech Stack:** cel din 4a. Nicio bibliotecă nouă.

**Spec:** `docs/superpowers/specs/2026-12-16-kotlin-native-android-design.md`, punctele 1 (profilul) și 4. Predecesor: `docs/superpowers/plans/2026-12-26-kotlin-etapa-4a-familia.md`. Urmează 4c: adăugarea din text, din poză și documentele atașate.

## Global Constraints

- **Rămân în vigoare toate constrângerile din etapele 1–4a** (`AppState` singurul drum de scriere; nimic scris cât timp preluarea e în curs; fără secrete în jurnal; texte ro din `src/parts`, en din `i18n-en.js`; ținte ≥ 48 dp; zi și noapte; TalkBack; foile prin `LtSheet`; nimic vizibil cu aplicația blocată; ce scrie omul rezistă la rotire și la blocare, fără starea salvată).
- **Site-ul e modelul; ultima definiție câștigă:** `q9w.html:111-152` (săptămâna cu bare, evenimentele de viață, meniul „+”), `q5f.html:5-40` și `q5h.html:12-28` (profilul), `q7z.html:50` (profilul și „Primii pași”), `q5f.html:28-40` (pașii), `q5e.html:62-74` (istoricul și costul mașinii), `q5c.html:68-77` (săptămâna), `q5f.html:80-99` (anul).
- **Ecranul gol și tutorialul** vin din ramura `origin/primul-termen`: `git show origin/primul-termen:src/parts/q9z.html` și `src/tests/t60.py`. Oracolele pentru ele se fac din codul acelei ramuri, nu din `src/parts` de aici. Ramura nu se unește.
- **Fără termene de exemplu:** la încărcare se scot elementele cu `ex` (`mig` din ramură), iar `ExamplesCard` dispare. Un termen real nu se atinge.
- Pașii, istoricul pe termen, rezumatul săptămânal și grupurile Facturi, Casă, Sănătate, Documente, Taxe sunt Control pe site; aici sunt deschise tuturor, cu comentariul `shortcut:` că `gate` și limitele vin la etapa 6. Ce e ascuns din panou (`fHid`) rămâne tot pentru etapa 6.
- „Primii pași” (`fsCard`), întrebările de la prima pornire și cadourile sau ideile din „Anul tău” țin de etapele 5 și 7. „Anul tău” arată doar rândurile care au de unde veni în Kotlin plus cele cu date deja în agendă (`ch`, `tl`, `saved`, `ppl`), ca pe site.

## Review Focus

1. **Scoaterea exemplelor** nu are voie să piardă un termen adevărat, să schimbe ordinea sau să trimită ștergeri greșite spre cont. Test în Task 1.
2. **„Eveniment de viață” apăsat de două ori, sau pentru un plan deja adăugat,** nu dublează termene; o mașină nouă nu se creează a doua oară. Test în Task 1.
3. **Date la margine:** eveniment pe 31 ianuarie sau 29 februarie, o dată trecută, nuntă peste mai puțin de 180 de zile, schimbarea orei, săptămâna care trece prin Anul Nou, „Anul tău” pe 1 ianuarie. Test în Task 1.
4. **Tutorialul întrerupt** (rotire, blocare, ieșire din aplicație la pasul 2, înapoi din telefon): nimic salvat pe jumătate, ce s-a scris rămâne. Test în Task 2.
5. **Un pas bifat, adăugat sau scos** cât timp formularul are și alte modificări nesalvate: nici pasul, nici modificările nu se pierd. Test în Task 3.

---

### Task 1: Regulile în `:core`, cu oracol din site

**Files:** Create: `android/core/src/main/kotlin/ro/latimp/core/` `LifeEvents.kt`, `Profile.kt`, `Steps.kt`, `Recap.kt`. Modify: `State.kt` (scoaterea exemplelor la încărcare), `android/tools/web-fixtures.mjs`, filtrul de căi din `android-native.yml`. Test: câte un fișier în `core/src/test`.

**Interfaces — Produces:**

```kotlin
object LifeEvents {
    enum class Kind { car, move, baby, wed, trip, job }
    data class Row(val i: Int, val g: String, val t: String, val name: String, val date: LocalDate, val rep: Int, val dup: Boolean)
    fun defaultDate(kind: Kind, today: LocalDate): LocalDate
    fun rows(state: JsonObject, kind: Kind, base: LocalDate, today: LocalDate): List<Row>
    fun add(state: JsonObject, kind: Kind, rows: List<Row>, now: LocalDateTime, newId: () -> String): JsonObject // cu mașina și `hab`, ca `lifeAdd`
}
object Profile {
    val KEYS: List<String>                                   // car, apt, house, rent, kids, pet
    fun suggestions(state: JsonObject): List<Pair<String, String>>  // (grup, tip), în ordinea site-ului
    fun select(state: JsonObject, keys: List<String>): JsonObject
    fun skip(state: JsonObject, g: String, t: String): JsonObject
    fun hide(state: JsonObject): JsonObject
    fun draft(state: JsonObject, g: String, t: String, today: LocalDate): JsonObject // ciorna din `profAdd`
}
object Steps {
    fun suggested(item: JsonObject): List<String>
    fun add(state: JsonObject, id: String, text: String): JsonObject   // cel mult 12, 60 de caractere
    fun toggle(state: JsonObject, id: String, i: Int): JsonObject
    fun remove(state: JsonObject, id: String, i: Int): JsonObject
    fun progress(item: JsonObject): Pair<Int, Int>?                    // null fără pași
}
object Recap {
    fun week(state: JsonObject, today: LocalDate): Week   // lista (0..7 zile), suma abonamentelor, barele (0..6), totalul, zile de naștere, ziua plină, cele două butoane
    fun weekKey(today: LocalDate): String; fun showWeek(state: JsonObject, today: LocalDate): Boolean
    fun year(state: JsonObject, today: LocalDate): Year   // câmpurile din `yrData`
    fun carYear(state: JsonObject, carId: String, today: LocalDate): Pair<Double, Int>?
}
```

- Oracolul rulează `lifeOpen`/`lifeAdd`, `profSugs`, `stepAdd`/`stepTg`/`stepDel`, `wkBody`, `yrData`, `carCost` din site, cu `uid` și ceasul fixate, pe stări cu diacritice, câmpuri lipsă și tipuri greșite.
- Numele puse de `lifeAdd` și de pași rămân în română în date, ca pe site; traducerea e doar la afișare acolo unde site-ul o face.

- [ ] **Step 1: Oracolul și testele care pică:** `lifeRowsMatchWebOracle`, `lifeAddMatchesWebOracle`, `lifeAddTwiceAddsNothing`, `profileMatchesWebOracle`, `stepsMatchWebOracle`, `weekMatchesWebOracle`, `yearMatchesWebOracle`, `carYearMatchesWebOracle`, `examplesLeaveRealItemsStay`, `examplesRemovedDoNotDeleteInCloud`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin core: evenimente de viață, profil, pași și rezumate, cu oracol din site"`

---

### Task 2: Ecranul gol, tutorialul, profilul și „Eveniment de viață”

**Files:** Create: `app/.../first/FirstItem.kt` (ecranul gol și tutorialul), `app/.../first/ProfileCard.kt` (cardul și foaia), `app/.../edit/LifeSheet.kt`. Modify: `agenda/AgendaScreen.kt` (fără `ExamplesCard`), `edit/AddMenu.kt`, `ui/Shell.kt`, șirurile ro și en. Test: `FirstItemTest.kt`, `LifeSheetTest.kt`.

- Ecranul gol: în „Toate” fără niciun termen cele șase începuturi, „Altceva”, „Nu știi cu ce să începi?”; în Abonamente fără abonamente, varianta lui. „Din poză” vine la 4c.
- Tutorialul: trei pași cu întrebările și textele din ramură; al treilea arată cardul adevărat (componenta din Agendă, fără butoane active) și zilele de memento din `firstRem`. Salvarea trece prin `ItemRules.save`, deci întrebarea despre memento-uri de după primul termen (3b) apare ca de obicei.
- Profilul: cardul „Ce să urmărim pentru tine?”, „De completat” (listă la o agendă nouă, un rând când sunt cel puțin 3 termene), foaia cu alegerile. „Adaugă” deschide formularul cu ciorna.
- „Eveniment de viață” în meniul „+”, înaintea lui „Altceva”; foaia cu cele șase evenimente, data, rândurile bifabile (cele existente oprite, cu „există deja în agendă”), numărul pe buton. Data prin selectorul de dată din formular.

- [ ] **Step 1: Capturile de pe site** în `android/docs/ref/4b/` (ecranul gol și tutorialul din ramura `primul-termen`), zi și noapte.
- [ ] **Step 2: Testele care pică:** `emptyAgendaOffersSixStarts`, `emptySubscriptionsHasItsOwnStart`, `tutorialSavesThroughItemRules`, `tutorialExplainsMissingNameAndDate`, `tutorialSurvivesRotationAndLock`, `backGoesOneStepBack`, `leavingSavesNothing`, `noExamplesAnywhere`, `profileProposesAndSkips`, `profileRowWithThreeItems`, `profileAddOpensDraft`, `lifeEventAddsPlan`, `lifeEventDisablesExisting`, `lifeEventKeepsChoicesOnRotation`, `hiddenWhileLocked`, `englishTexts`.
- [ ] **Step 3: Run — pică · Step 4: Implementare · Step 5: Run — trece**
- [ ] **Step 6: Commit:** `git commit -m "Kotlin app: primul termen pas cu pas, profilul și evenimentele de viață"`

---

### Task 3: Pașii și istoricul pe termen, „Săptămâna ta”, „Anul tău”

**Files:** Create: `app/.../edit/StepsBlock.kt`, `app/.../agenda/WeekCard.kt`, `app/.../ui/YearSheet.kt`. Modify: `edit/EditSheet.kt`, `agenda/AgendaScreen.kt` (eticheta „2/3 pași”, cardul săptămânii), `agenda/CarSheet.kt` sau vederea Auto (costul pe 12 luni, unde îl arată site-ul), `remind/NotifScreen.kt` („Vezi cum arată”), `ui/Shell.kt`, șirurile ro și en. Test: `StepsTest.kt`, `RecapScreenTest.kt`.

- Pașii apar doar la un termen salvat, cu propunerile pe tip, „Pas nou”, bifare și scoatere; se salvează pe loc, ca pe site, fără să atingă ce e nesalvat în formular.
- Istoricul: ultimele 10, cu data, suma și kilometrii; textul site-ului când e gol.
- „Săptămâna ta”: cardul în Agendă când `nt.wk` e pornit și săptămâna nu a fost închisă (`wkd`); barele, cele trei cifre, ziua plină și cel mult două butoane (Rezolvă sau salt la card). Barele au descriere pentru TalkBack; site-ul nu o are. Aceeași foaie din „Vezi cum arată”.
- „Anul tău în LaTimp”: rândul din Mai mult, foaia și „Copiază rezumatul”.

- [ ] **Step 1: Capturile de pe site · Step 2: Testele care pică:** `stepsSaveAtOnceAndKeepDraft`, `suggestedStepsByType`, `twelveStepsAtMost`, `stepsTagOnCard`, `historyShowsLastTen`, `weekCardFollowsTheSwitch`, `closedWeekReturnsNextMonday`, `weekButtonsOpenSolveOrJump`, `weekPreviewFromNotifications`, `yearCountsAndCopies`, `carYearCost`, `hiddenWhileLocked`, `englishTexts`.
- [ ] **Step 3: Run — pică · Step 4: Implementare · Step 5: Run — trece**
- [ ] **Step 6: Commit:** `git commit -m "Kotlin app: pași, istoric, săptămâna și anul"`

---

### Task 4: Proba pe emulator

**Files:** Modify: scripturile probei (jobul care are loc), `android/tools/`.

1. Instalare curată: ecranul gol, tutorialul pentru RCA până la „Salvează în agendă”; cardul apare, iar pe disc e un singur termen, fără `ex`.
2. Peste aplicația Capacitor cu exemplele ei și un termen real: exemplele dispar, termenul real rămâne.
3. „Eveniment de viață” → „Mașină nouă”: termenele apar o singură dată și după repornire.
4. Un pas bifat rămâne bifat după repornire; „Săptămâna ta” cu bare.
5. Capturi zi și noapte, comparate cu `android/docs/ref/4b/`.

- [ ] **Step 1: Pașii și rularea · Step 2: Proba completă e verde**
- [ ] **Step 3: Commit:** `git commit -m "Kotlin CI: proba primului termen și a rezumatelor"`

---

## După 4b

- 4c: adăugarea rapidă din text, „Din poză” (citirea pe server, cu acord) și documentele atașate (Storage).
- Etapa 7: întrebările de la prima pornire și „Primii pași”.
