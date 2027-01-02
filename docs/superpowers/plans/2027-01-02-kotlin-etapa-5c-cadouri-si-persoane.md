# LaTimp Kotlin, etapa 5c: Cadouri și persoane — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** fișele persoanelor, ideile de cadou cu căutări în magazine și cadourile familiei merg în aplicația nativă și se arată exact când le arată și site-ul.

**Architecture:** `People` și `Gifts` în `:core`, funcții pure pe `S.ppl`, cu oracol din site. În `:app`, `people/` are fișa și foaia „Persoană nouă”, iar `free/` primește segmentul „Cadouri”. Familia trimite și primește deja cadourile (4a); aici se văd.

**Tech Stack:** cel din 5b. Nicio bibliotecă, permisiune sau cerere nouă.

**Spec:** `docs/superpowers/specs/2026-12-16-kotlin-native-android-design.md`, punctul 7. **Inventarul:** `docs/superpowers/plans/2027-01-01-kotlin-etapa-5-inventar.md`, secțiunile 1.2, 1.6, 2, 3, 7, 8.

## Ce vede omul azi

În panou „Idei de cadou (AI)” e pe „off”, deci site-ul ascunde segmentul Cadouri și butonul „Idei de cadou”; „Fișa” de pe zilele de naștere se vede. Aplicația face la fel și le arată singură când le pornești din panou.

## Global Constraints

- **Rămân toate constrângerile din etapele 1–5b.** Forma `S.ppl` nu se schimbă; unirea între telefoane rămâne regula site-ului.
- **Vizibilitatea:** Cadouri, „Idei de cadou” și persoanele din ele doar dacă `flags.gifts` nu e `false` și `plans.features.gift_ideas.tier` nu e `off`, citite din copia panoului; fără copie, ascunse. `shortcut:` regula generală a planurilor vine la etapa 6.
- **Notele despre persoane și cadourile sunt private:** sub ecranul de blocare, în afara jurnalului, a stării salvate a activității și a pachetului familiei (acolo pleacă doar `{p,t,me}` la cele bifate „Arată familiei”, ca azi).
- Linkurile: doar `https`, expresia curățată și codată ca pe site. Un model de afiliere din panou cere `https` și `{q}` și se vede mereu eticheta „link afiliat”. Aplicația nu scrie prețuri.
- **Abateri aprobate (de spus):** „Idei de cadou” de pe un card alege persoana cardului; deschiderea unei fișe nu creează o persoană goală; nota de sub idei spune că sunt idei de bază, aceleași pentru oricine.

## Review Focus

1. **Aceeași persoană scrisă diferit** („Ana”, „ANA ”, „Ană”), două persoane cu același nume, nume foarte lung sau doar emoji. Test în Task 1.
2. **Date stricate sau vechi** în `ppl` (listă, cadouri fără titlu, peste 30): fișa se deschide, nimic bun nu se pierde. Test în Task 1.
3. **Ștergerea** unei persoane cu date în agendă, cadou scos din greșeală, atingere dublă pe „Am luat-o”. Test în Task 2.
4. **Familia:** cadou bifat, apoi debifat sau luat; ieșirea din familie; surpriza nu ajunge la cel care primește cadoul fără avertisment, dacă site-ul avertizează. Test în Task 2.
5. **Panoul schimbat cât ecranul e deschis:** segmentul dispare fără cădere și fără să lase omul pe un ecran gol. Test în Task 3.

---

### Task 1: Regulile, în `:core`

**Files:** Create: `core/.../People.kt`, `core/.../Gifts.kt`, oracolul `people-cases.json`; `leisure.json` primește textele cadourilor. Modify: `android/tools/web-fixtures.mjs`, `ConfigCache.kt` (steagul). Test: `PeopleTest.kt`, `GiftsTest.kt`.

- [ ] **Step 1: Testele care pică:** `peopleMatchWebOracle`, `sameNameSamePerson`, `datesOfPerson`, `duplicateDateWarns`, `giftAddShareBuyDelete`, `givenKeepsYear`, `damagedPeopleSkippedNotLost`, `openingCreatesNobody`, `shopLinksMatchWeb`, `affiliateNeedsHttpsAndQ`, `contextMatchesWeb`, `familyGiftsForPerson`, `flagReadsPanel`, `searchFindsPeople`, `everyVisibleTextHasEnglish`
- [ ] **Step 2–4 · Step 5: Commit:** `git commit -m "Kotlin core: persoane și cadouri"`

### Task 2: Fișa persoanei

**Files:** Create: `app/.../people/PersonSheet.kt`. Modify: `agenda/CardActions.kt` („Fișa”), `SearchSheet.kt`, `ui/Shell.kt`, șirurile. Test: `app/.../people/PersonTest.kt`.

- [ ] **Step 1: Testele care pică:** `cardOpensPerson`, `noteSavedAndKept`, `addDateOpensForm`, `giftsTickShareBuyRemove`, `removedGiftCanBeUndone`, `familySeesOnlyShared`, `familyGiftsShown`, `deleteOnlyWithoutDates`, `doubleTapOnce`, `searchOpensPerson`, `yearCountsGiven`, `stateSurvivesRotationAndLock`, `privateUnderLock`, `englishTexts`
- [ ] **Step 2–4 · Step 5: Commit:** `git commit -m "Kotlin app: fișa persoanei"`

### Task 3: Segmentul „Cadouri”

**Files:** Create: `app/.../free/GiftsView.kt`. Modify: `free/FreeScreen.kt`, meniul filei, `CardActions.kt` („Idei de cadou”), subtitlul ecranului, șirurile. Test: `free/GiftsTest.kt`.

- [ ] **Step 1: Testele care pică:** `hiddenWhenPanelSaysOff`, `shownWhenTurnedOn`, `disappearsWhileOpen`, `examplesFill`, `ideasWithTwoShops`, `saveForPerson`, `cardChoosesItsPerson`, `linkOpensOnlyHttps`, `affiliateIsLabelled`, `baseIdeasNoteIsHonest`, `subtitleFollowsFlag`, `stateSurvives`, `englishTexts`
- [ ] **Step 2–4 · Step 5: Commit:** `git commit -m "Kotlin app: idei de cadou"`

### Task 4: Proba pe emulator

Jobul `5c`: panou cu cadouri oprite și pornite; cadou salvat pentru Ana, arătat familiei pe al doilea cont; linkul deschis; persoanele din aplicația veche apar după actualizare; PIN peste fișă; zi, noapte, engleză, 320 dp, 200%.

- [ ] **Step 1: Pașii și rularea · Step 2: Proba completă e verde · Step 3: Commit**
