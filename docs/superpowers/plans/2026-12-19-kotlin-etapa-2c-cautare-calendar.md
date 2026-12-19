# LaTimp Kotlin, etapa 2c: căutare, calendar, filtre, insulă, bara de jos — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Agenda din aplicația Kotlin capătă restul ecranului site-ului:
- filtrele pe grupuri, cu vederea lor (abonamente, Auto pe mașini);
- căutarea;
- calendarul pe luni;
- bara de jos plutitoare, cu meniurile ei (filtrele stau în meniul Agendei);
- insula de sus „vie” din 1.39: pastila neagră mereu sus, cu fața, alertele și mesajele aplicației;
- fundalul estompat sub foi și meniuri.

> **Revizuit după Task 1 (19 dec.):** site-ul publicat (1.39, fără `__ltNav0`) nu folosește insula din `q8k` și rândul de filtre, ci insula vie din `q9i`, bara de unelte din `q9v` (Caută · Listă/Calendar · Filtre) și meniurile barei din `q8l`. Sarcinile 2–7 urmează site-ul publicat. Task 1 rămâne valabil.

Totul se comportă ca site-ul pentru un utilizator gratuit.

**Architecture:**
- Regulile fără ecran intră în `:core`, verificate cu oracol din JavaScript-ul site-ului, ca în etapele 2a–2b2: filtrarea și numărătorile, căutarea, grila lunii, zilele libere legale, eticheta insulei.
- Ecranele sunt Compose, în `agenda/` și `ui/`.
- Agenda rămâne o coloană derulabilă (`Column` + `ScrollState`), nu `LazyColumn`. Are zeci de elemente, iar insula și „du-mă la card” au nevoie de pozițiile reale ale cardurilor.

**Tech Stack:** cel din 2b2. Fără biblioteci noi (nici Haze pentru estompare).

**Spec:** `docs/superpowers/specs/2026-12-16-kotlin-native-android-design.md`, „Funcții de adus la paritate”, punctul 2: „listă și calendar, filtre, căutare; inelul cu următorul termen, «Ce urmează» și insula de sus”. Predecesor: `docs/superpowers/plans/2026-12-18-kotlin-etapa-2b2-actiuni-card.md` (gata, `304e8d6`).

## Global Constraints

- **Rămân în vigoare toate constrângerile din etapele 1, 2a, 2b1 și 2b2:**
  - `minSdk` 24 / `targetSdk` 36, versiuni fixate exact, fără secrete;
  - paleta din `q1.html`, greutăți 800/700/400, fontul Jakarta;
  - texte ro din `src/parts/*.html` și en din `i18n-en.js`, copiate exact;
  - `today` ca parametru în `:core`;
  - un singur drum de scriere (`AppState`), fără scrieri cât timp preluarea e în curs;
  - compilare doar în GitHub Actions pe ramura `kotlin`;
  - un termen deschis și salvat fără modificări rămâne identic octet cu octet;
  - țintele de atingere au cel puțin 48 dp;
  - `reduceMotion(state, ctx)` oprește animațiile.
- **Ultima definiție câștigă:** ordinea din `src/build.sh`. Exemple pentru 2c:
  - `agenda` e suprascrisă în `q7z`, `q9i` și `q9y`;
  - `calView` e învelită în `q8k`, care adaugă „Ce urmează” și butoanele rapide;
  - `nxGo` e suprascrisă în `q9v`;
  - `swap` e învelită în `q8h`.
- **Utilizator gratuit:** ce site-ul ascunde (`can()` fals, `gate()`, `fHid`) nu apare și primește un comentariu `shortcut:` pentru etapa 6. Exemple: `car_km` (butonul Kilometri), `custom_reminder` (deci `mT(x)` = `max(1, maxT)`). Limitele `FREE_*` și `gate("cat_extra")` rămân deschise, ca până acum.
- **Starea vederii** (filtrul `FIL`, vederea `CALV` „Listă/Lună”, luna `CMO`, ziua `CDAY`) e stare de ecran:
  - se păstrează la rotire (`rememberSaveable`);
  - nu se scrie în `buzunar.v2`;
  - la repornire, ca pe site, aplicația începe cu „Toate” și „Listă”.
- **Ce nu intră în 2c** (fiecare cu comentariu `shortcut:`):
  - cardurile de bani de la filtrele Abonamente/Facturi (`moneyCard`, `budCard`, `useCard`): planul 2d;
  - grupurile „Persoane”, „Idei salvate” și „Liste” din căutare: etapele 4 și 5, când există ecranele lor;
  - „Din poză”: etapa 3;
  - cardul sponsorizat: etapa 6.
- **Estomparea** (`Modifier.blur`) funcționează doar de la Android 12 (API 31). Pe versiunile mai vechi rămâne doar voalul colorat, fără eroare. Comentariu `shortcut:`.

## Review Focus

1. **Căutare cu diacritice și majuscule:** „masina” găsește „Mașină”, iar „ITP” găsește „itp”, după `dia()` al site-ului. Test în Task 1: `searchMatchesWebOracle` (cazuri cu ă/â/î/ș/ț și ş/ţ cu sedilă).
2. **Un filtru care rămâne gol** (ultimul termen din grup e șters sau mutat în alt grup): apare starea goală a site-ului, numărătorile se actualizează și nimic nu se blochează. Test în Task 3: `emptyFilterAfterDeleteShowsSiteEmptyState`.
3. **Luna care începe duminica și februarie bisect:** grila are decalajul corect (luni prima zi), iar ziua de azi vine din `today`, nu din ceasul telefonului. Test în Task 1: `monthGridMatchesWebOracle` (februarie 2028, iunie 2025, decembrie 2026).
4. **Insula când nu e nimic urgent sau când ultimul termen urgent e rezolvat cât panoul e deschis:** pastila arată „Nimic de rezolvat”, iar panoul se strânge singur (`ltiSync`). Test în Task 6: `islandIdleWithoutUrgent`, `bigPanelClosesWhenNothingUrgent`.
5. **Atingerea unui rezultat din căutare cu alt filtru activ sau din vederea „Lună”:** filtrul trece pe „Toate”, vederea pe „Listă”, cardul vine în centru și clipește. Test în Task 4: `searchResultResetsViewAndFlashes`.

---

### Task 1: Regulile vederii în `:core`, cu oracol, plus capturile de referință

**Files:**
- Modify: `android/tools/web-fixtures.mjs` (scrie `view-cases.json`)
- Create: `android/core/src/main/kotlin/ro/latimp/core/AgendaView.kt`
- Test: `android/core/src/test/kotlin/ro/latimp/core/AgendaViewTest.kt`
- Create: `android/docs/ref/2c/ref2c.py` și capturile `50-filter-sub.png`, `51-filter-auto.png`, `52-search.png`, `53-month.png`, `54-month-day.png`, `55-island.png`, `56-island-open.png`, `57-menu-blur.png`, după modelul `android/docs/ref/2b2/ref2b2.py` (aceleași date `refshots.items`, 390×844, utilizator gratuit)

**Interfaces:**
- Produces, în `ro.latimp.core`, `object AgendaView`:
  - `fun filtered(items: List<JsonObject>, fil: String, today: LocalDate): List<JsonObject>`: `FIL=="all"` sau `x.g==FIL`, sortat după zile rămase, ca `agenda()` din `q3a`;
  - `fun chips(items: List<JsonObject>): List<Pair<String, Int>>`: `"all"` și apoi `ItemRules.GORD`, cu numărătoarea din `q3a` (la „Toate” se numără tot, inclusiv exemplele);
  - `fun dia(s: String): String`: identic cu `dia` din `q3c` (inclusiv ş/ţ cu sedilă);
  - `fun search(state: JsonObject, q: String, today: LocalDate): List<JsonObject>?`: întoarce `null` sub 2 litere. Altfel caută termenele care nu sunt exemple și au potrivire în `ttl`, `note`, `TYN[t]` sau `GN[g]`, maximum 12, în ordinea din `srRun`;
  - `data class Day(val date: LocalDate, val today: Boolean, val holiday: String?, val dot: Agenda.Sev?, val count: Int)`;
  - `fun month(items: List<JsonObject>, today: LocalDate, cmo: Int, maxT: Int): Pair<Int, List<Day>>`: decalajul de început (luni = 0) și zilele lunii `today + cmo`, cu punctul `d` (≤1 zi), `wa` (≤ `mT`) sau niciunul, ca `calView` din `q5e`;
  - `fun holidays(year: Int): List<Pair<LocalDate, String>>`: `holYear` din `q4c`, cu Paștele ortodox; zilele care coincid se unesc cu „, ”, ca `HOL`;
  - `fun upcoming(items: List<JsonObject>, today: LocalDate, n: Int = 10): List<JsonObject>`: `islNext` (n = 1) și `nxHtml` (n = 10);
  - `fun islandWhen(left: Int, open: Boolean = false): String`: pe pastilă „azi” / „mâine” / „în N zile”; cu `open = true`, pentru panoul deschis, „Azi” / „Mâine” / „Peste N zile”.

- [ ] **Step 1: Capturile de referință.** Rulează `ref2c.py` local (Playwright e preinstalat, site-ul se construiește cu `src/build.sh` ca în 2b2) și pune PNG-urile în `android/docs/ref/2c/`. Pentru insulă, derulează până când inelul iese din ecran. Pentru `57`, deschide meniul „+”.
- [ ] **Step 2: Oracolul.** `web-fixtures.mjs` evaluează `chips`, `filtered` (fiecare filtru), `srRun` (doar grupul Termene, pe `dia`), `calView` (zilele și punctele, din HTML-ul generat), `holYear` (2025–2030) și `islNext`/`nxHtml` pe starea de test. Lunile din Review Focus 3 și cazurile de diacritice din Review Focus 1 intră în cazuri.
- [ ] **Step 3: Testele care pică:** `chipsMatchWebOracle`, `filteredMatchesWebOracle`, `searchMatchesWebOracle`, `searchUnderTwoLettersIsNull`, `monthGridMatchesWebOracle`, `holidaysMatchWebOracle`, `upcomingMatchesWebOracle`.
- [ ] **Step 4: Run — pică · Step 5: Implementare · Step 6: Run — trece** (CI pe `kotlin`; generatorul nu are deviere).
- [ ] **Step 7: Commit:** `git commit -m "Kotlin core: filtrele, căutarea, luna și zilele libere, cu oracol; capturile 2c"`

---

### Task 2: Bara de jos plutitoare, meniurile ei și fundalul estompat

**Files:**
- Modify: `ui/Shell.kt`, `ui/Motion.kt`, `edit/EditSheet.kt`, `edit/AddMenu.kt`, foile din `agenda/` (voalul comun), șirurile ro și en
- Create: `android/app/src/main/kotlin/ro/latimp/app/ui/NavMenu.kt`, `android/app/src/main/kotlin/ro/latimp/app/ui/Backdrop.kt`
- Test: `android/app/src/test/kotlin/ro/latimp/app/ui/NavBarTest.kt`

**Interfaces:**
- Consumes: `AgendaView.chips` (Task 1).
- Produces:
  - `fil: String` și `calv: String` („list” / „month”), ambele saveable, ridicate în `Shell`; Task 3–6 le folosesc;
  - `@Composable fun NavMenu(tab: Tab, …)`;
  - `rememberBackdrop()` și `Modifier.backdropBlur(b)`, pe care foile și meniurile le anunță cât timp sunt deschise.

Ce arată, după `.pn`/`.nmenu`/`navMenuHtml`/`show`/`hide` (`q8l`), `.ov` (`q1`), `.amenu`/`.ascrim` (`q8i`, `q8l`) și capturile `57`, `58`:
- **Bara:**
  - pastilă plutitoare de maximum 420 dp, centrată, peste bara sistemului;
  - fundalul e culoarea cardului la 86%, cu umbra și conturul site-ului;
  - fila aleasă are pastila verde (`--gr`), cu text alb și pictogramele site-ului; pastila alunecă între file;
  - fiecare filă are săgeata mică (`nch`);
  - conținutul își rezervă loc dedesubt, ca ultimul card și „+” să nu stea sub bară.
- **Meniul filei:** atingerea filei active deschide meniul ei, care crește din bară (`barClip`). Escape, o atingere pe voal sau o nouă atingere pe filă îl închid. Atingerea altei file închide meniul și schimbă fila.
- **Meniul Agendei:**
  - titlul „Agendă”, cu filtrul activ;
  - „Ce vezi”: filtrele cu numărătoarea lor, ca butoane-radio;
  - „Cum arată”: „Listă” și „Calendar”;
  - rândurile „Statistici pe categorii” și instrumentele (`A.t`) ajung în 2d și etapele următoare, deci sunt ascunse acum, cu `shortcut:`.
- **Meniurile „Timp liber” și „Mai mult”:** vin cu etapele 5 și 7, deci acum atingerea filei active nu face nimic acolo (`shortcut:`).
- **Voalul și estomparea:**
  - sub foi: estompare de 6 dp și voalul `#0b0a1a` la 60%;
  - sub meniul barei și meniurile „+” și „⋯”: estompare de 18 dp și `rgb(var(--sd)/.18)`;
  - meniurile au fundalul cardului la 92%;
  - sub Android 12 rămâne doar voalul (`shortcut:`);
  - intrarea durează 250 ms, iar cu `reduceMotion` e instantanee.

- [ ] **Step 1: Testele care pică:**
  - `bottomBarIsFloatingPillMax420`;
  - `selectedTabPillMoves`;
  - `activeTabOpensMenu`;
  - `agendaMenuListsFiltersWithCounts`;
  - `agendaMenuSwitchesView`;
  - `otherTabClosesMenuAndSwitches`;
  - `lastCardNotUnderBar`;
  - `sheetOpensBackdrop`;
  - `menuOpensBackdrop`;
  - `noBlurBelowApi31DoesNotCrash` (`@Config(sdk = [30])`);
  - `tabTargetsAre48dp`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: bara de jos plutitoare, meniul Agendei și fundalul estompat"`

---

### Task 3: Bara de unelte, „Ce urmează” și vederea fiecărui filtru

**Files:**
- Modify: `agenda/AgendaScreen.kt`, `ui/Shell.kt`, șirurile ro și en
- Create: `android/app/src/main/kotlin/ro/latimp/app/agenda/CarSheet.kt`
- Test: `android/app/src/test/kotlin/ro/latimp/app/agenda/FiltersTest.kt`

**Interfaces:**
- Consumes: `fil`/`calv` și `NavMenu` (Task 2); `AgendaView.filtered`, `AgendaView.upcoming` (Task 1); `ItemRules` (mașinile).

Ce arată, după `agenda()` final (`q3a` → `q7z` → `q9i` → `q9y`), `navHarvest` din `q9v` și capturile `50`, `51`:
- **Ordinea de sus:** cardul eroului; „Ce urmează” (benzile orizontale `nxHtml`, fără primul termen când acesta e deja în erou și e peste mai mult de 0 zile); apoi bara de unelte.
- **„Ce urmează” în listă:** atingerea unui termen aduce cardul în centru și îl face să clipească (`nxGo` din `q9v`).
- **Bara de unelte:** „Caută” (Task 4), comutatorul „Listă / Calendar” (Task 5) și „Filtre”. „Filtre” deschide meniul Agendei din Task 2 și arată „Filtre · <grup>” evidențiat când filtrul nu e „Toate”.
- **„Abonamente”:** eroul devine „Plătești acum / X lei/lună / Y lei pe an, în N abonamente”, cu „Economisești … lei pe lună” dacă sunt abonamente marcate de anulat. Cardurile de bani rămân pentru 2d (`shortcut:`).
- **„Auto” cu mașini:**
  - termenele se grupează pe mașini (`autoView`), cu titlul mașinii, „Editează” și „Adaugă mașină”;
  - o mașină fără termene arată „Nu are termene încă.” și „Adaugă un termen” (`addForCar`);
  - foaia mașinii (`editCar`/`saveCar`/`delCar`) are ștergere în doi pași, care șterge și termenele mașinii;
  - „Kilometri” e ascuns (`car_km`, `shortcut:`), iar `carCost` intră doar dacă nu e blocat pentru utilizatorul gratuit.
- **Stările goale** ale site-ului (`emptyX()` pentru grupurile plătite, altfel „Nimic aici încă”) și **paginarea** `ledgerPage` (60, apoi „Arată încă N din M”).

- [ ] **Step 1: Testele care pică:**
  - `heroThenUpcomingThenToolbar`;
  - `upcomingTapScrollsAndFlashes`;
  - `filterButtonShowsActiveGroup`;
  - `filterSubShowsMonthlyTotalHero`;
  - `filterAutoGroupsByCar`;
  - `carSheetDeleteTwoStepRemovesCarItems`;
  - `emptyFilterAfterDeleteShowsSiteEmptyState`;
  - `ledgerPagesAt60`;
  - `filterSurvivesRotation`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: bara de unelte, Ce urmează sus și vederile filtrelor"`

---

### Task 4: Căutarea

**Files:**
- Create: `android/app/src/main/kotlin/ro/latimp/app/agenda/SearchSheet.kt`
- Modify: `AgendaScreen.kt`, `ui/Shell.kt`
- Test: `android/app/src/test/kotlin/ro/latimp/app/agenda/SearchTest.kt`

**Interfaces:**
- Consumes: `AgendaView.search` (Task 1), `fil`/`calv` (Task 2), `flash(id)` din `Shell`.
- Produces: `fun jumpTo(id: String)` în `Shell`. Pune `fil = "all"` și `calv = "list"`, aduce cardul `c_<id>` în centru și îl face să clipească. Task 6 îl folosește la „Deschide”.

Ce arată, după `srBtn`/`srOpen`/`srRun`/`srGo` (`q5f`) și captura `52`:
- Butonul „Caută” stă în bara de unelte, cu lupa și descrierea „Caută în aplicație”.
- Foaia „Caută”:
  - câmpul primește focus imediat, maximum 60 de caractere, cu textul de ajutor „Termene, persoane, idei, liste”;
  - sub 2 litere apare „Scrie cel puțin două litere.”;
  - rezultatele apar sub titlul „Termene”: titlul, apoi „grup · dată”, și „›”;
  - fără rezultate apare „Nimic găsit pentru „…”.”;
  - rezultatele se anunță ca regiune live pentru TalkBack.
- Atingerea unui rezultat închide foaia și cheamă `jumpTo`.

- [ ] **Step 1: Testele care pică:**
  - `searchOpensWithFocus`;
  - `searchShowsTwoLetterHint`;
  - `searchFindsWithoutDiacritics`;
  - `searchNoResultsMessage`;
  - `searchResultResetsViewAndFlashes`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: căutarea în Agendă"`

---

### Task 5: Calendarul

**Files:**
- Create: `android/app/src/main/kotlin/ro/latimp/app/agenda/MonthView.kt`
- Modify: `AgendaScreen.kt`, `ui/Shell.kt`, șirurile ro și en
- Test: `android/app/src/test/kotlin/ro/latimp/app/agenda/MonthViewTest.kt`

**Interfaces:**
- Consumes: `AgendaView.month`, `AgendaView.holidays`, `AgendaView.upcoming` (Task 1); `calv` (Task 2); cardul din 2b2; `ItemRules.draftNew`.
- Produces: `cmo: Int` și `cday: String`, saveable, în `Shell`.

Ce arată, după `calView` (`q5e`), învelișul din `q8k`, `nxGo` (`q9v`) și capturile `53`, `54`:
- **„Listă / Calendar”:** schimbarea golește ziua aleasă. În calendar, „Ce urmează” apare deasupra grilei, iar atingerea unui termen deschide luna și ziua lui.
- **Grila:**
  - antetul are „‹”, luna și anul cu majusculă (en: numele din `Locale`) și „›”;
  - zilele L M M J V S D;
  - ziua de azi e marcată;
  - zilele libere legale au cifra colorată;
  - punctul are culoarea severității;
  - fiecare zi are descrierea „data, N termene, sărbătoare”;
  - o glisare orizontală schimbă luna;
  - sub grilă apare nota „Punct: termen. Cifră colorată: zi liberă legală.”.
- **Ziua aleasă:**
  - titlul e „data · sărbătoare”;
  - urmează „Adaugă în ziua asta”, „Azi” și „Închide ziua”;
  - apoi cardurile zilei. Dacă ziua e goală, apar „Nimic în ziua asta.” și „Adaugă un termen”, care deschide foaia nouă cu data aleasă (`calAdd`).
  - Intrarea cu arc respectă `reduceMotion`.

- [ ] **Step 1: Testele care pică:**
  - `calendarShowsGridAndLegend`;
  - `dayTapShowsItsCards`;
  - `emptyDayAddPrefillsDate`;
  - `upcomingStripOpensDay`;
  - `swipeChangesMonth`;
  - `holidayDayHasDescription`;
  - `todayButtonReturnsToCurrentMonth`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: calendarul"`

---

### Task 6: Insula vie de sus

**Files:**
- Modify: `android/tools/web-fixtures.mjs`, `AgendaView.kt` (adaugă `urgent`), `ui/Shell.kt` (mesajele trec prin insulă), `AgendaScreen.kt`
- Create: `android/app/src/main/kotlin/ro/latimp/app/ui/Island.kt`
- Test: `android/core/src/test/kotlin/ro/latimp/core/AgendaViewTest.kt` (`urgentMatchesWebOracle`), `android/app/src/test/kotlin/ro/latimp/app/ui/IslandTest.kt`

**Interfaces:**
- Consumes: `jumpTo` (Task 4); `Actions.renew` prin `AppState.update` și garda de 600 ms; `Actions` pentru „amânat” (`snzOn`); `reduceMotion`.
- Produces:
  - `AgendaView.urgent(state: JsonObject, today: LocalDate, maxT: Int, now: Instant): List<JsonObject>`: `urg()` din `q9i`, adică fără exemple, fără cele amânate, cu `left ≤ mT` (pentru utilizatorul gratuit `mT = max(1, maxT)`), sortate;
  - `fun islandMsg(text: String, kind: Kind? = null)`, care înlocuiește mesajele `Snackbar` simple. `Kind` e ok / er / inf / busy / wait, iar `kind()` din `q9i` se aplică pe textul românesc;
  - `AgendaView.islandWhen` (insula veche) se șterge.

Ce arată, după `q9i` și capturile `58`, `59`:
- **Pastila, mereu sus pe toate filele:**
  - fundal în degrade `#232a1f` → `#11160f` → `#090c07`, cu umbrele site-ului; conținutul își rezervă loc sus;
  - „Nimic de rezolvat”: doar fața, care clipește la 3,6 s, se uită spre deget și doarme între 23 și 7, după ceasul injectat;
  - urgente: „!” roșu (ceva a expirat) sau galben (curând), cu descrierea „A expirat ceva. Atinge pentru detalii” sau „De rezolvat curând. Atinge pentru detalii”;
  - compactă (doar un punct) cât e deschisă o foaie sau un câmp are focus.
- **Panoul mare (atingere pe „!”):**
  - „Atenție · A expirat ceva” sau „Curând · De rezolvat curând”;
  - lista termenelor urgente, ca în `alertsPlus`;
  - butoanele `DONE[g]`/„Gata” (doar dacă primul termen a expirat, nu e automat și nu e abonament) și „Deschide” (`jumpTo`);
  - voalul sau o nouă atingere îl închid;
  - se strânge singur când nu mai e nimic urgent.
- **Mesajele aplicației** apar în pastilă:
  - culorile după `kind`; durată 3,2 s, iar 5,2 s pentru erori;
  - o eroare nu e acoperită de un mesaj obișnuit, care așteaptă la rând;
  - atingerea fixează mesajul;
  - glisarea în sus îl închide;
  - TalkBack îl citește ca regiune live.
- **„Anulează” la ștergere:** rămâne cum e, dacă pe site nu trece prin `toast`. Implementatorul verifică și raportează.
- **Fața și animațiile** se opresc cu `reduceMotion`. Cu modul simplu (`ui.simple`), fața e ascunsă.

- [ ] **Step 1: Testele care pică:**
  - `urgentMatchesWebOracle`;
  - `islandIdleWithoutUrgent`;
  - `islandRedWhenExpired`;
  - `islandCompactWhileSheetOpen`;
  - `bigPanelListsUrgentAndOpens`;
  - `bigPanelDoneRenewsOnce`;
  - `bigPanelClosesWhenNothingUrgent`;
  - `messagesGoThroughIsland`;
  - `errorNotCoveredByInfo`;
  - `faceSleepsAtNight`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: insula vie de sus, cu alertele și mesajele"`

---

### Task 7: Proba pe emulator și capturile

**Files:**
- Modify: `.github/android-shots.sh`, `android/tools/ui.mjs`, linia `git add` din `.github/workflows/android-native.yml`

După pașii din 2b2 (care rămân verzi, la fel ca poarta logcat), jobul `shots` mai face:
1. Atinge fila Agendă activă și alege „Abonamente” din meniu. Verifică „Filtre · Abonamente” și eroul „Plătești acum”.
2. Deschide „Caută”, scrie „netf”, atinge rezultatul și verifică că filtrul a revenit la „Toate” și că Netflix e vizibil.
3. Trece pe „Calendar”, atinge ziua unui termen și verifică cardul zilei. Apoi „Adaugă în ziua asta” → salvează → verifică pe disc, cu `node`, data noului termen.
4. Verifică insula cu „!” pentru termenul care a expirat din datele de test. O atinge și verifică panoul.
5. Deschide meniul „+” și face captura.

Capturile `menu.png`, `search.png`, `calendar.png`, `island.png` și `blur.png` se pun pe `kotlin-shots` și se compară cu `android/docs/ref/2c/*.png`. Diferențele se trec în raport.

- [ ] **Step 1: Pașii și rularea** `gh workflow run android-native.yml --ref kotlin -f shots=true`
- [ ] **Step 2: Verificare.** Jobul e verde, iar capturile sunt aduse cu `git show origin/kotlin-shots:<nume>.png` și comparate.
- [ ] **Step 3: Commit:** `git commit -m "Kotlin CI: proba meniului, căutării, calendarului și insulei pe emulator"`

---

## După 2c
- Capturile se trimit utilizatorului.
- Planul 2d: banii pe abonamente și facturi (bulele pe categorii, `moneyCard`, `budCard`, `useCard`, „Statistici pe categorii”), apoi etapa 3 (cont, server, FCM, widget, PIN).
