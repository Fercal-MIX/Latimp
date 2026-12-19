# LaTimp Kotlin, etapa 2c: căutare, calendar, filtre, insulă, bara de jos — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Agenda din aplicația Kotlin capătă restul ecranului site-ului:
- filtrele pe grupuri, cu vederea lor (abonamente, Auto pe mașini);
- căutarea;
- calendarul pe luni;
- insula de sus, care apare când inelul iese din ecran;
- bara de jos plutitoare;
- fundalul estompat sub foi și meniuri.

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
2. **Un filtru care rămâne gol** (ultimul termen din grup e șters sau mutat în alt grup): apare starea goală a site-ului, numărătorile se actualizează și nimic nu se blochează. Test în Task 2: `emptyFilterAfterDeleteShowsSiteEmptyState`.
3. **Luna care începe duminica și februarie bisect:** grila are decalajul corect (luni prima zi), iar ziua de azi vine din `today`, nu din ceasul telefonului. Test în Task 1: `monthGridMatchesWebOracle` (februarie 2028, iunie 2025, decembrie 2026).
4. **Insula fără termen viitor sau cu termenul șters cât e deschisă:** insula nu apare, respectiv se închide singură. Test în Task 5: `islandHiddenWithoutUpcoming`, `islandClosesWhenItemDeleted`.
5. **Atingerea unui rezultat din căutare cu alt filtru activ sau din vederea „Lună”:** filtrul trece pe „Toate”, vederea pe „Listă”, cardul vine în centru și clipește. Test în Task 3: `searchResultResetsViewAndFlashes`.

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

### Task 2: Filtrele și vederea fiecărui filtru

**Files:**
- Modify: `android/app/src/main/kotlin/ro/latimp/app/agenda/AgendaScreen.kt`, `ui/Shell.kt`, șirurile ro și en
- Create: `android/app/src/main/kotlin/ro/latimp/app/agenda/CarSheet.kt`
- Test: `android/app/src/test/kotlin/ro/latimp/app/agenda/FiltersTest.kt`

**Interfaces:**
- Consumes: `AgendaView.chips`, `AgendaView.filtered` (Task 1); `ItemRules` (mașinile: `carsMigrate`, ștergere).
- Produces: `fil: String` (saveable) ridicat în `Shell`, transmis la `AgendaScreen(…, fil, onFil)`. Task 3 îl schimbă pe „all”.

Ce arată, după `agenda()` final (`q3a`, apoi `q7z`/`q9i`/`q9y`) și capturile `50`, `51`:
- **Rândul de filtre** sub rândul de unelte: „Toate N”, apoi grupurile în ordinea `GORD`, cu numărătoarea lor. Rândul derulează orizontal, iar filtrul ales vine la vedere, ca în `q2:154`.
- **„Abonamente”:** eroul devine „Plătești acum / X lei/lună / Y lei pe an, în N abonamente”, cu „Economisești … lei pe lună” dacă sunt abonamente marcate de anulat. Cardurile de bani rămân pentru 2d (`shortcut:`).
- **„Auto” cu mașini:** termenele se grupează pe mașini (`autoView`), cu titlul mașinii, „Editează” și „Adaugă mașină”. O mașină fără termene arată „Nu are termene încă.” și „Adaugă un termen”, cu mașina deja aleasă (`addForCar`). Foaia mașinii (`editCar`/`saveCar`/`delCar`) are ștergere în doi pași, care șterge și termenele mașinii, ca pe site. Butonul „Kilometri” e ascuns (`car_km`, `shortcut:`). `carCost` intră doar dacă nu e blocat pentru utilizatorul gratuit.
- **Stările goale** sunt cele ale site-ului (`emptyX()` pentru grupurile plătite, altfel „Nimic aici încă”).
- **Paginarea** `ledgerPage`: primele 60, apoi „Arată încă N din M”.

- [ ] **Step 1: Testele care pică:**
  - `chipsShowCountsInSiteOrder`;
  - `filterSubShowsMonthlyTotalHero`;
  - `filterAutoGroupsByCar`;
  - `carSheetDeleteTwoStepRemovesCarItems`;
  - `emptyFilterAfterDeleteShowsSiteEmptyState`;
  - `ledgerPagesAt60`;
  - `filterSurvivesRotation`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: filtrele Agendei, vederea Abonamente și Auto pe mașini"`

---

### Task 3: Căutarea

**Files:**
- Create: `android/app/src/main/kotlin/ro/latimp/app/agenda/SearchSheet.kt`
- Modify: `AgendaScreen.kt` (rândul de unelte `.tb`), `ui/Shell.kt`
- Test: `android/app/src/test/kotlin/ro/latimp/app/agenda/SearchTest.kt`

**Interfaces:**
- Consumes: `AgendaView.search` (Task 1), `fil`/`onFil` (Task 2), `flash(id)` din `Shell` (2b2).
- Produces: `fun jumpTo(id: String)` în `Shell`. Pune `fil = "all"` și `calv = "list"`, aduce cardul `c_<id>` în centrul ecranului și îl face să clipească.

Ce arată, după `srBtn`/`srOpen`/`srRun`/`srGo` (`q5f`) și captura `52`:
- În rândul de unelte: butonul „Caută” (lupa și textul, descriere „Caută în aplicație”) și, lângă el, comutatorul „Listă / Lună” (Task 4).
- Foaia „Caută”:
  - câmpul primește focus imediat, maximum 60 de caractere, cu textul de ajutor „Termene, persoane, idei, liste”;
  - sub 2 litere apare „Scrie cel puțin două litere.”;
  - rezultatele apar sub titlul „Termene”: titlul termenului, apoi „grup · dată”, și „›”;
  - fără rezultate apare „Nimic găsit pentru „…”.”;
  - rezultatele se anunță pentru TalkBack (regiune live).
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

### Task 4: Calendarul pe luni

**Files:**
- Create: `android/app/src/main/kotlin/ro/latimp/app/agenda/MonthView.kt`
- Modify: `AgendaScreen.kt`, `ui/Shell.kt`, șirurile ro și en
- Test: `android/app/src/test/kotlin/ro/latimp/app/agenda/MonthViewTest.kt`

**Interfaces:**
- Consumes: `AgendaView.month`, `AgendaView.holidays`, `AgendaView.upcoming` (Task 1); cardul din 2b2; `ItemRules.draftNew` (Adaugă cu data aleasă).
- Produces: `calv: String` („list” / „month”), `cmo: Int`, `cday: String` (saveable, în `Shell`).

Ce arată, după `calView` din `q5e`, învelișul din `q8k`, `nxGo` din `q9v` și capturile `53`, `54`:
- **Comutatorul „Listă / Lună”.** O schimbare golește ziua aleasă.
- **„Ce urmează”** deasupra grilei: primele 10 termene viitoare. Atingerea unuia sare la luna și ziua lui (`nxGo`).
- **Grila:**
  - antetul are „‹”, „Luna AAAA” cu majusculă (în en, numele lunii din `Locale`) și „›”;
  - zilele L M M J V S D;
  - ziua de azi e marcată;
  - zilele libere legale au cifra colorată;
  - punctul are culoarea severității (`d` / `wa` / neutru);
  - fiecare zi are descrierea „data, N termene, sărbătoare”;
  - o glisare orizontală pe grilă schimbă luna (`calFx`);
  - sub grilă apare nota „Punct: termen. Cifră colorată: zi liberă legală.”.
- **Ziua aleasă:**
  - titlul e „data · sărbătoare”;
  - urmează butoanele rapide „Adaugă în ziua asta”, „Azi” și „Închide ziua”;
  - apoi cardurile zilei (aceleași carduri și acțiuni ca în listă). Dacă ziua e goală, apar „Nimic în ziua asta.” și „Adaugă un termen”, care deschide foaia nouă cu data aleasă (`calAdd`).
- **Intrarea zilei** cu arc respectă `reduceMotion`.

- [ ] **Step 1: Testele care pică:**
  - `monthViewShowsGridAndLegend`;
  - `dayTapShowsItsCards`;
  - `emptyDayAddPrefillsDate`;
  - `upcomingStripJumpsToDay`;
  - `swipeChangesMonth`;
  - `holidayDayHasDescription`;
  - `todayButtonReturnsToCurrentMonth`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: calendarul pe luni"`

---

### Task 5: Insula de sus

**Files:**
- Create: `android/app/src/main/kotlin/ro/latimp/app/agenda/Island.kt`
- Modify: `AgendaScreen.kt` (raportează poziția inelului și a titlurilor de lună), `ui/Shell.kt`
- Test: `android/app/src/test/kotlin/ro/latimp/app/agenda/IslandTest.kt`

**Interfaces:**
- Consumes: `AgendaView.upcoming(…, n = 1)`, `AgendaView.islandWhen` (Task 1); `Actions.renew` prin `AppState.update` și garda de 600 ms (2b2).

Ce arată, după `q8k` (`islNext`/`islPaint`/`islToggle`/`islScroll`) și capturile `55`, `56`:
- **Când apare:** insula intră de sus doar pe fila Agendă, când nicio foaie nu e deschisă, există un termen viitor și inelul eroului a ieșit din ecran. Când inelul revine, iese.
- **Pastila:**
  - culorile sunt fundal `#11160f`, text `#f4f2ea` și accent `#f29a6e`;
  - conține inelul mic de progres (`max(6, 100 − min(100, zile×3))`), titlul termenului și „azi / mâine / în N zile”;
  - în vederea „Listă”, când citești o lună alta decât prima, pastila arată numele lunii (pictograma de calendar și luna), ca `islScroll`.
- **Atingerea deschide panoul:**
  - „Azi/Mâine/Peste N zile · data”, apoi titlul mare;
  - butoanele: `DONE[g]` (doar dacă grupul e `auto` sau are `XT`) cheamă `renew`, „Deschide” deschide editarea, „Închide” închide panoul;
  - o atingere în afara panoului îl închide;
  - animația cu arc respectă `reduceMotion`.
- **Accesibilitate:** pastila e buton, cu descrierea „Următorul termen” și starea extins sau restrâns.

- [ ] **Step 1: Testele care pică:**
  - `islandShowsWhenRingScrolledOut`;
  - `islandHiddenWithoutUpcoming`;
  - `islandHiddenWhileSheetOpen`;
  - `islandShowsMonthLabelWhileReading`;
  - `islandOpenDoneRenewsOnce`;
  - `islandClosesWhenItemDeleted`;
  - `islandTapOutsideCloses`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: insula de sus"`

---

### Task 6: Bara de jos plutitoare și fundalul estompat

**Files:**
- Modify: `ui/Shell.kt`, `ui/Motion.kt`, `edit/EditSheet.kt`, `edit/AddMenu.kt`, foile din `agenda/` (voalul comun)
- Create: `android/app/src/main/kotlin/ro/latimp/app/ui/Backdrop.kt`
- Test: `android/app/src/test/kotlin/ro/latimp/app/ui/BackdropTest.kt`

**Interfaces:**
- Produces:
  - `@Composable fun rememberBackdrop(): Backdrop`, cu `val open: Boolean`;
  - `Modifier.backdropBlur(b: Backdrop)`, pus pe conținutul ecranului;
  - foile și meniurile îl anunță cât timp sunt deschise.

Ce arată, după `.pn` (`q1`, `q8l`), `.ov` (`q1:170`), `.amenu`/`.ascrim` (`q8i`, `q8l`) și captura `57`:
- **Bara de jos:**
  - pastilă plutitoare de maximum 420 dp lățime, centrată, cu margine față de marginile ecranului și peste bara sistemului;
  - fundalul e culoarea cardului la 86% opacitate, cu umbra și conturul site-ului;
  - fila aleasă are pastila verde (`--gr`) cu text alb, care alunecă între file (`prfl`), cu pictogramele site-ului;
  - conținutul Agendei își rezervă loc dedesubt, ca ultimul card și „+” să nu stea sub bară.
- **Sub foi:** conținutul din spate se estompează cu 6 dp, peste un voal `#0b0a1a` la 60% (`99`).
- **Sub meniurile „+” și „⋯”:** estompare de 18 dp și voalul `rgb(var(--sd)/.18)`. Meniul are fundalul cardului la 92%.
- **Sub Android 12:** doar voalul, fără estompare (`shortcut:`).
- **Animații:** intrarea și ieșirea voalului durează 250 ms, iar cu `reduceMotion` sunt instantanee.

- [ ] **Step 1: Testele care pică:**
  - `bottomBarIsFloatingPillMax420`;
  - `selectedTabPillMoves`;
  - `lastCardNotUnderBar`;
  - `sheetOpensBackdrop`;
  - `menuOpensBackdrop`;
  - `noBlurBelowApi31DoesNotCrash` (Robolectric `@Config(sdk = [30])`);
  - `tabTargetsAre48dp`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: bara de jos plutitoare și fundalul estompat"`

---

### Task 7: Proba pe emulator și capturile

**Files:**
- Modify: `.github/android-shots.sh`, `android/tools/ui.mjs`, linia `git add` din `.github/workflows/android-native.yml`

După pașii din 2b2 (care rămân verzi, la fel ca poarta logcat), jobul `shots` mai face:
1. Alege filtrul „Abonamente” și verifică pe ecran eroul „Plătești acum”.
2. Deschide „Caută”, scrie „netf”, atinge rezultatul și verifică că filtrul a revenit la „Toate” și că Netflix e vizibil.
3. Trece pe „Lună”, atinge ziua unui termen și verifică cardul zilei. Apoi „Adaugă în ziua asta” → salvează → verifică pe disc, cu `node`, data noului termen.
4. Derulează până când inelul iese din ecran și verifică insula. O atinge și verifică panoul.
5. Deschide meniul „+” și face captura.

Capturile `filters.png`, `search.png`, `month.png`, `island.png` și `blur.png` se pun pe `kotlin-shots` și se compară cu `android/docs/ref/2c/*.png`. Diferențele se trec în raport.

- [ ] **Step 1: Pașii și rularea** `gh workflow run android-native.yml --ref kotlin -f shots=true`
- [ ] **Step 2: Verificare.** Jobul e verde, iar capturile sunt aduse cu `git show origin/kotlin-shots:<nume>.png` și comparate.
- [ ] **Step 3: Commit:** `git commit -m "Kotlin CI: proba filtrelor, căutării, calendarului și insulei pe emulator"`

---

## După 2c
- Capturile se trimit utilizatorului.
- Planul 2d: banii pe abonamente și facturi (bulele pe categorii, `moneyCard`, `budCard`, `useCard`), apoi etapa 3 (cont, server, FCM, widget, PIN).
