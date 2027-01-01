# LaTimp Kotlin, etapa 5a: Timp liber — idei, salvate, liste, weekend, provocare — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** meniul „Timp liber” din aplicația nativă dă idei, le păstrează și le pune în agendă, ca pe site, fără nicio cerere nouă pe rețea.

**Architecture:**
- `Leisure` și `Breaks` în `:core`, funcții pure pe starea de acum (`S.saved`, `S.tl`, `S.ch`), cu oracol din site. Textele și ideile se generează din site în `leisure.json` (ro și en), ca `actions-defaults.json`.
- `free/` în `:app`: ecranul cu segmente, peste `Shell`, `Pills`, `SheetScaffold` și `EditSheet` existente. Alegerile și rezultatele stau într-o clasă ca `FirstText`, deci trec de rotire și blocare.

**Tech Stack:** cel din 4c. Nicio bibliotecă nouă, nicio permisiune nouă.

**Spec:** `docs/superpowers/specs/2026-12-16-kotlin-native-android-design.md`, punctul 7. **Inventarul site-ului:** `docs/superpowers/plans/2027-01-01-kotlin-etapa-5-inventar.md` (definițiile câștigătoare cu fișier și linie; secțiunile 1.0, 1.1, 1.3, 2, 3, 4, 7, 8).

## Ordinea etapei 5

- **5a (aici):** ce vede omul azi și nu cere rețea. **5b:** vremea automată, Lângă mine, votul (locație aproximativă, serverul). **5c:** Cadouri și persoane; apoi, împreună cu etapa 6, inteligența artificială și „Din poză”: toate sunt oprite azi din panou, deci nu le vede nimeni.

## Global Constraints

- **Rămân în vigoare toate constrângerile din etapele 1–4c.** `src/parts` nu se schimbă. Interfața nu pomenește Claude.
- **Site-ul e modelul; ultima definiție câștigă** (inventarul). Forma stării nu se schimbă: `saved` `[{t<=80,d<=260,c<=24,m<=50,ts,ai?}]` cel mult 60, cele noi primele; `tl` `[{id,k,n<=80,dn}]` cel mult 300; `ch` `null|{on,m:{"YYYY-MM":{t<=80,d}}}` cel mult 60 de luni. Unirea între telefoane rămâne regula site-ului. Ce e stricat în stare se sare, nu oprește aplicația.
- În stare și în linkuri intră valorile în română; traducerea se face doar la afișare.
- Textele din panou (`fallback_ideas`, `challenge`, `try_lists`, `rules.events`) sunt nesigure: lungimile site-ului, doar adrese `https`, nicio interpretare de cod. Lipsa sau forma greșită înseamnă ideile din aplicație.
- **Nu pleacă nimic pe rețea** când ceri idei. Detaliile scrise nu intră în jurnal. Totul stă sub ecranul de blocare.
- Nu se arată nimic ce nu merge încă: fără segmentele „Lângă mine” și „Cadouri”, fără cardul vremii, fără vot, fără butoane de inteligență artificială. 5b și 5c le adaugă. Linia „Idei nelimitate în perioada de lansare.” rămâne, cu `shortcut:` pentru etapa 6.
- **Abateri aprobate (de spus):** foaia zilelor libere arată anul și sfârșitul adevărat; nota „Prognoza automată vine cu aplicația instalată” dispare; o idee salvată nu mai primește etichete după categoria aleasă acum; meniul fulgerător are ordinea segmentelor; culoarea `#c96f4a` din carusel se închide până trece de 4,5:1; fără reflexia culorii în bara de jos.

## Review Focus

1. **Lista din panou e de 120 de idei, aceeași categorie are zeci:** „Dă-mi idei” de mai multe ori la rând dă idei diferite, fără repetări în același set, și funcționează și fără nicio copie din panou. Test în Task 1 și 2.
2. **Stare stricată sau veche** (`saved` obiect, `tl` cu intrări fără nume, `ch.m` cu chei ciudate, peste limită): ecranul se deschide, nimic bun nu se pierde la salvare. Test în Task 1.
3. **Weekendul la margini:** duminică seara, 31 decembrie, Paște, minivacanță care trece în anul nou, schimbarea orei. Test în Task 1.
4. **Text scris, filtre și rezultate** la rotire, blocare, trecerea în Agendă și înapoi, oprirea aplicației de sistem. Test în Task 2.
5. **Apăsări duble:** „Salvează”, „Am făcut-o”, adăugarea în listă, bifarea unui film când provocarea e pornită: un singur rezultat. Test în Task 3.

---

### Task 1: Regulile și conținutul, în `:core`

**Files:** Create: `android/core/src/main/kotlin/ro/latimp/core/Leisure.kt`, `Breaks.kt`, `android/core/src/main/resources/web/leisure.json` (generat), oracolul `leisure-cases.json`. Modify: `android/tools/web-fixtures.mjs`, `app/.../cloud/ConfigCache.kt` (expune `content`), `core/.../AgendaView.kt` doar dacă sărbătorile trebuie împărțite. Test: `core/.../LeisureTest.kt`, `BreaksTest.kt`, `app/.../cloud/ConfigCacheTest.kt`.

**Interfaces — Produces:**
- `data class Idea(val t: String, val d: String, val c: String, val m: String)`; `data class Ask(val cat: String, val sit: String, val who: String?, val time: String?, val wx: String?, val energy: String?, val bud: String, val det: String)`.
- `object Leisure { fun dayTitle(now: LocalDateTime): String; fun suggestions(now: LocalDateTime): List<Ask>; fun surprise(r: Random): Ask; fun ideas(a: Ask, content: JsonObject?, r: Random): List<Idea>; fun refine(a: Ask, how: String): Ask; fun tags(i: Idea, a: Ask?): List<String>; fun save(s: JsonObject, i: Idea, now: Long): JsonObject; fun unsave(...); fun toDraft(i: Idea, today: LocalDate): JsonObject; fun listAdd/listDone/listDelete(...); fun challenge(content: JsonObject?, month: YearMonth): Challenge?; fun challengeSet/challengeDone/streak(...) }`. Numele pot fi strânse dacă iese mai scurt; raportul spune forma finală.
- `object Breaks { fun weekend(today: LocalDate): Pair<LocalDate, LocalDate>; fun weekendBusy(s, today); fun next(today: LocalDate): List<Break>; fun line(...) }`.

- [ ] **Step 1: Testele care pică:** `contentMatchesWeb`, `suggestionsMatchWebOracle`, `ideasMatchWebOracle`, `panelLinesParsed`, `brokenPanelFallsBack`, `askAgainGivesOtherIdeas`, `noRepeatsInOneSet`, `refineMatchesWebOracle`, `tagsMatchWebOracle`, `saveTogglesAndCaps`, `draftMatchesWeb`, `listsMatchWeb`, `tickingAListItemTicksTheMonth`, `streakAcrossYears`, `weekendOnSundayAndNewYear`, `breaksMatchWebOracle`, `damagedStateIsSkippedNotLost`, `everyVisibleTextHasEnglish`, `contentExposedFromCache`
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin core: ideile, listele, provocarea și zilele libere"`

---

### Task 2: Ecranul „Idei”

**Files:** Create: `app/.../free/FreeScreen.kt`, `free/IdeasView.kt`, `free/FreeText.kt`. Modify: `ui/Shell.kt` (`Tab.FREE`, meniul filei, întoarcerea la început), șirurile ro și en. Test: `app/.../free/IdeasTest.kt`.

- Ordinea din inventar 1.0 și 1.1, punctele 1, 3–6, 8, 9, 12. Segmentele: „Idei · Salvate[ N]”.
- Rezultatele: carusel cu indicatori când sunt cel puțin 2; cartonașul crește cu textul; TalkBack spune „2 din 6”. „Salvează/Salvată”, „Pune în agendă” (deschide formularul completat, nu salvează), „Pe hartă”.
- Chipurile au starea „selectat” în semantică; ținte de cel puțin 48 dp.

- [ ] **Step 1: Testele care pică:** `tabShowsIdeasInOrder`, `chipsFillTheRequest`, `askShowsIdeasAndNote`, `surpriseNeverPicksWords`, `refineChangesRequest`, `saveAndUnsave`, `toAgendaOpensFilledForm`, `mapOpensOnlyHttps`, `eventsOnlyInTwoCategories`, `stateSurvivesRotationLockAndTabs`, `worksWithoutPanelCopy`, `nothingLeavesThePhone`, `hiddenWhileLocked`, `carouselSaysPosition`, `tabMenuRows`, `englishTexts`
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: ecranul Idei din Timp liber"`

---

### Task 3: „Salvate”, listele, provocarea, weekendul și zilele libere

**Files:** Create: `free/SavedView.kt`, `free/ListsCard.kt`, `free/ChallengeCard.kt`, `free/WeekendCard.kt`. Modify: `ui/Island.kt` (`brLine`), `agenda/AgendaScreen.kt` (`brWarn`), `agenda/SearchSheet.kt` (grupurile „Idei salvate”, „Liste de încercat”), `money/` sau `year/` unde „Anul tău” arată cifrele din Timp liber, șirurile. Test: `SavedTest.kt`, `WeekendTest.kt`, `SearchTest.kt`.

- Inventarul 1.1 punctele 10, 11, foile „Zile libere și minivacanțe” și „Ce ai făcut nou?”, 1.3 fără vot, 1.6 (minivacanța din Agendă, căutarea). Cele 4 chipuri „Cum e vremea?” rămân (alegerea e a omului până la 5b).

- [ ] **Step 1: Testele care pică:** `savedListAndRemove`, `removedIdeaCanBeUndoneOrAsksAsOnSite`, `listsAddTickDelete`, `panelProposalsShown`, `challengeOnOffAndDone`, `doubleTapSavesOnce`, `weekendCardSaysWhatIsInAgenda`, `weekendIdeasFillTheRequest`, `holidaySheetShowsYears`, `islandAndAgendaSayTheBreak`, `searchFindsSavedAndLists`, `yearCountsLeisure`, `savedSyncsWithAccount`, `hiddenWhileLocked`, `englishTexts`
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: salvate, liste, provocarea lunii și zilele libere"`

---

### Task 4: Proba pe emulator

Un job `5a` după modelul `4c`. Cel puțin: idei cu conținut din panou și fără; salvează, repornire, pune în agendă; film bifat care bifează și luna; PIN peste rezultate; datele din aplicația veche (`saved`, `tl`, `ch`) apar după actualizare; zi, noapte, engleză, 320 dp, text la 200%; niciun trafic la „Dă-mi idei” (jurnalul serverului fals).

- [ ] **Step 1: Pașii și rularea · Step 2: Proba completă e verde**
- [ ] **Step 3: Commit:** `git commit -m "Kotlin CI: proba ideilor din Timp liber"`
