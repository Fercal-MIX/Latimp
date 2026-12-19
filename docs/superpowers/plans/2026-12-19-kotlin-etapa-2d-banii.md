# LaTimp Kotlin, etapa 2d: banii pe abonamente și facturi — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** aplicația Kotlin arată banii ca site-ul publicat:
- „Banii mei”: blocul din fila Mai mult și ecranul cu bulele pe categorii, care se împart în plățile lor, plus „Estimări”;
- la filtrele Abonamente și Facturi: „Pe lună, în total”, „Bugetul lunii” și foaia „Următoarele 12 luni”;
- două rămășițe din 2c: „+” sub meniul Agendei deschis și cardul „Exemple” la locul lui.

**Architecture:**
- Calculele intră în `:core`, în `Money.kt`, verificate cu oracol din JavaScript-ul site-ului, ca în etapele 2a–2c.
- Așezarea bulelor (`abPack`) e tot în `:core`: e deterministă și are test.
- Ecranele sunt Compose: `money/` pentru Banii mei și foaia de prognoză, `agenda/` pentru cardurile de la filtre.
- Bulele se mișcă cu arcuri Compose (`Animatable` + `spring`), cu parametrii din `abStep`.

**Tech Stack:** cel din 2c. Fără biblioteci noi.

**Spec:** `docs/superpowers/specs/2026-12-16-kotlin-native-android-design.md`, „Funcții de adus la paritate”, punctul 2: „banii pe abonamente și facturi (bule pe categorii)”. Predecesor: `docs/superpowers/plans/2026-12-19-kotlin-etapa-2c-cautare-calendar.md` (gata, `2b30176`).

## Global Constraints

- **Rămân în vigoare toate constrângerile din etapele 1–2c:**
  - `minSdk` 24 / `targetSdk` 36, versiuni fixate exact, fără secrete;
  - paleta din `q1.html` (culorile bulelor din `ABCOL`, `q8j` + `est` din `q9v`), greutăți 800/700/400, fontul Jakarta;
  - texte ro din `src/parts/*.html` și en din `i18n-en.js`, copiate exact;
  - `today` ca parametru în `:core`;
  - un singur drum de scriere (`AppState`), fără scrieri cât timp preluarea e în curs;
  - compilare doar în GitHub Actions pe ramura `kotlin`;
  - un termen deschis și salvat fără modificări rămâne identic octet cu octet;
  - ținte de atingere ≥ 48 dp; `reduceMotion(state, ctx)` oprește animațiile (bulele, numărătoarea, trecerea listei).
- **Ultima definiție câștigă** (ordinea din `src/build.sh`). Pentru 2d:
  - `abData` e învelită în `q9v` (adaugă „Estimări”); `abText` și `more` la fel (titlul „Banii mei”, nota de jos);
  - `moneyCard` e învelită în `q8a` (butonul „Următoarele 12 luni”).
- **Ce vede utilizatorul.** Pe serverul de acum e pornită lansarea gratuită (`app_config.app.mon.free = true`), deci site-ul arată cardurile Control (`monthly_total`, `budget`) oricui. `still_using` e oprit din panou (`off`), deci „Mai folosești …?” nu apare nimănui.
  - În 2d, „Pe lună, în total”, „Bugetul lunii” și „Următoarele 12 luni” se arată, ca acum pe site. Comentariu `shortcut:` că `can()` din configurația serverului vine la etapa 6.
  - `useCard` nu se face: comentariu `shortcut:` (oprit din panou; etapa 6).
  - „Banii mei” nu are `can()` pe site: se arată mereu.
- **Fila Mai mult** primește doar blocul „Banii mei” deasupra textului de acum. Restul filei (grupurile, meniul din bară cu rândul „Banii mei”) vine la etapa 7, cu comentariu `shortcut:`.
- **Starea vederii** (categoria deschisă `ABOPEN`, ecranul Banii mei deschis) e stare de ecran (`rememberSaveable`), nu se scrie în `buzunar.v2`.

## Review Focus

1. **Termene fără sumă sau cu sumă ciudată** (`p` lipsă, 0, negativ, text), abonamente anuale și prețuri în valută: nu apar în bule, anualele se împart la 12, nimic nu dă `NaN`. Test în Task 1: `moneyMatchesWebOracle` (cazuri cu `p` = `""`, `"abc"`, `-5`, `c = "y"`, `cur = "EUR"`).
2. **O singură categorie sau o singură plată:** bula încape în figură (factorul 0,8 din `abLayout`), fără împărțire la zero. Test în Task 1: `packSingleBubbleFits`; în Task 3: `singlePaymentCategoryOpens`.
3. **Bugetul cu valori aiurea** (gol, negativ, zecimale, ≥ 10.000.000): se salvează ca `budSet` (rotunjit sau 0). Test în Task 1: `budgetSetNormalizesLikeSite`.
4. **Ultima plată a categoriei deschise e ștearsă sau mutată** (din foaia de editare deschisă din Banii mei): ecranul revine la toate categoriile, ca `abView` (`ABOPEN = null`). Test în Task 3: `openCategoryVanishesReturnsToAll`.
5. **Înapoi în Banii mei:** întâi iese din categorie, apoi din Banii mei, apoi la Agendă, ca `keydown Escape` din `q8j` și Înapoi de pe Android. Test în Task 3: `backLeavesCategoryFirst`.

---

### Task 1: Calculele banilor în `:core`, cu oracol, plus capturile de referință

**Files:**
- Modify: `android/tools/web-fixtures.mjs` (scrie `money-cases.json`)
- Create: `android/core/src/main/kotlin/ro/latimp/core/Money.kt`
- Test: `android/core/src/test/kotlin/ro/latimp/core/MoneyTest.kt`
- Create: `android/docs/ref/2d/ref2d.py` și capturile `60-sub-money.png`, `61-forecast.png`, `62-more-block.png`, `63-banii.png`, `64-banii-cat.png`, după modelul `ref2c.py` (390×844). Scriptul pornește site-ul cu `S.pro = true`, ca utilizatorii din lansarea gratuită.

**Interfaces:**
- Produces, în `ro.latimp.core`, `object Money`:
  - `fun catOf(x: JsonObject): String`: `abCatOf` din `q8j` (regulile `ABC`, `cat` salvat, `fac`);
  - `fun monthly(x: JsonObject): Double`: `abMo`;
  - `data class Pay(val id: String, val name: String, val v: Double, val yearly: Boolean, val d: String)`, `data class Cat(val k: String, val pays: List<Pay>, val v: Double)`;
  - `fun cats(items: List<JsonObject>): List<Cat>`: `abData` din `q8j` învelită de `q9v` (cu „Estimări”: `p / rep` pentru celelalte grupuri cu `rep > 0`), sortat descrescător, plățile la fel;
  - `data class Sum(val sub: Double, val fac: Double, val est: Double) { val t get() = sub + fac + est }`; `fun sum(items: List<JsonObject>): Sum`: `moneySum` din `q9v`;
  - `data class Total(val subs: Double, val bills: List<Pair<String, Double>>, val total: Double, val changes: List<Triple<JsonObject, Double, Double>>)`; `fun total(items: List<JsonObject>, today: LocalDate): Total?`: `moneyCard` (null când nu sunt abonamente și nici facturi cu sumă; `changes` = prețurile schimbate în ultimul an, din `ph`);
  - `fun budSet(bud: JsonObject?, key: String, raw: String): JsonObject`: `budSet` din `q5e`;
  - `data class Month(val d: LocalDate, val v: Double, val items: List<Pair<JsonObject, Double>>)`; `fun forecast(items: List<JsonObject>, today: LocalDate): Triple<List<Month>, Double, Double>`: `fcData` din `q8a` (lunile, totalul, media); lunile grele = `v > avg * 1,3`;
  - `data class Bubble(val x: Double, val y: Double, val r: Double)`; `fun pack(radii: List<Double>, cx: Double, cy: Double, lim: Double): List<Bubble>`: `abPack`, identic pas cu pas (260 de iterații).

- [ ] **Step 1: Capturile de referință.** Rulează `ref2d.py` local și pune PNG-urile în `android/docs/ref/2d/`: filtrul Abonamente cu cardurile, foaia „Următoarele 12 luni”, fila Mai mult cu blocul, Banii mei, Banii mei cu o categorie deschisă.
- [ ] **Step 2: Oracolul.** `web-fixtures.mjs` evaluează `abCatOf`, `abMo`, `abData` (învelită), `moneySum`, partea de date din `moneyCard`, `budSet`, `fcData` și `abPack` pe starea de test, plus cazurile din Review Focus 1 și 3.
- [ ] **Step 3: Testele care pică:** `catOfMatchesWebOracle`, `moneyMatchesWebOracle`, `totalMatchesWebOracle`, `forecastMatchesWebOracle`, `budgetSetNormalizesLikeSite`, `packMatchesWebOracle`, `packSingleBubbleFits`.
- [ ] **Step 4: Run — pică · Step 5: Implementare · Step 6: Run — trece** (CI pe `kotlin`; generatorul nu are deviere).
- [ ] **Step 7: Commit:** `git commit -m "Kotlin core: banii pe categorii, totalul, bugetul și prognoza, cu oracol; capturile 2d"`

---

### Task 2: Cardurile de bani la Abonamente și Facturi, cu „Următoarele 12 luni”

**Files:**
- Create: `android/app/src/main/kotlin/ro/latimp/app/agenda/MoneyCards.kt`, `android/app/src/main/kotlin/ro/latimp/app/money/ForecastSheet.kt`
- Modify: `agenda/AgendaScreen.kt`, `ui/Shell.kt` (foaia), șirurile ro și en
- Test: `android/app/src/test/kotlin/ro/latimp/app/agenda/MoneyCardsTest.kt`

**Interfaces:**
- Consumes: `Money.total`, `Money.budSet`, `Money.forecast`; `AppState.update`.
- Produces: `@Composable fun MoneyCard(t: Money.Total, onForecast: () -> Unit)`, `@Composable fun BudgetCard(bud: JsonObject?, subsAndBills: Double, onSet: (key: String, raw: String) -> Unit)`, `@Composable fun ForecastSheet(state: JsonObject, today: LocalDate, onDismiss: () -> Unit)`.

Locul cardurilor e cel din pagina construită a site-ului (`q3a:93`, după învelitorile din `q7z`/`q9i`/`q9y`), verificat pe `60-sub-money.png`. „Bugetul lunii” scrie `bud` prin `AppState.update` la confirmarea câmpului (`onchange` pe site: pierderea focusului sau Gata pe tastatură), nu la fiecare literă.

- [ ] **Step 1: Testele care pică:**
  - `moneyCardsOnlyOnSubAndBills` (la Toate/Auto nu apar);
  - `totalShowsBillsByTypeAndYear` („Pe lună, în total”, rândurile pe tip, „Cam … lei pe an”);
  - `priceChangesListed` („Prețuri schimbate în ultimul an” cu „vechi → nou lei”);
  - `budgetWritesOnConfirmOnly` (o singură scriere, cu valoarea normalizată);
  - `budgetWarnsWhenOverspent` („Bugetul pentru ieșiri depășește ce rămâne după plăți.”);
  - `forecastShowsHeavyMonthsAndPutAside` („Pune deoparte cam … lei pe lună”, „Lunile grele”).
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: totalul lunar, bugetul și prognoza pe 12 luni la Abonamente și Facturi"`

---

### Task 3: „Banii mei”: blocul din Mai mult și ecranul cu bule

**Files:**
- Create: `android/app/src/main/kotlin/ro/latimp/app/money/MoneyBlock.kt`, `android/app/src/main/kotlin/ro/latimp/app/money/MoneyScreen.kt`, `android/app/src/main/kotlin/ro/latimp/app/money/Bubbles.kt`
- Modify: `ui/Shell.kt` (fila Mai mult, Înapoi, foaia de editare deschisă și de aici), șirurile ro și en
- Test: `android/app/src/test/kotlin/ro/latimp/app/money/MoneyScreenTest.kt`

**Interfaces:**
- Consumes: `Money.cats`, `Money.sum`, `Money.pack`; `EditSheet` din `edit/`.
- Produces: `@Composable fun MoneyBlock(s: Money.Sum, onOpen: () -> Unit)`, `@Composable fun MoneyScreen(state: JsonObject, open: String?, onOpenCat: (String?) -> Unit, onEdit: (id: String) -> Unit, onAdd: () -> Unit, still: Boolean)`.

Comportamentul e al site-ului (`q8j` + `q9v`):
- blocul: „Banii mei”, totalul pe lună, Abonamente / Facturi / Estimări, bara în trei culori; fără sume, textul „Adaugă sume la abonamente și facturi …”;
- ecranul: titlul „Banii mei” (sau numele categoriei), subtitlul, „‹ Toate”, totalul cu numărătoare de 600 ms (ease-out cubic), „pe lună, … pe an”;
- figura: bule cu arcuri (poziție: rigiditate 170, amortizare 19; rază: 190 și 16, din `abStep`), eticheta doar pe bulele destul de mari, cercul „membrană” din spate; la atingere, categoria se împarte în plățile ei, iar celelalte categorii devin bule mici pe margine (`abLayout`);
- lista de sub figură se schimbă cu trecerea de 200 ms; o categorie se deschide, o plată deschide foaia de editare;
- starea goală cu „Adaugă un abonament” (trece la Agendă și deschide foaia), nota despre anuale și euro, nota din `q9v`;
- TalkBack: fiecare bulă e buton cu „nume, X lei pe lună”; bulele ascunse nu primesc focus.

- [ ] **Step 1: Testele care pică:**
  - `moreTabShowsMoneyBlock` (cu sume și fără);
  - `bubbleTapOpensCategory` (titlul, subtitlul „N plăți · X% din total”, lista plăților);
  - `singlePaymentCategoryOpens`;
  - `paymentRowOpensEditSheet`;
  - `openCategoryVanishesReturnsToAll`;
  - `backLeavesCategoryFirst`;
  - `emptyStateAddsSubscription`;
  - `reduceMotionSnapsBubbles`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: Banii mei, cu bulele pe categorii și estimările"`

---

### Task 4: Rămășițele din 2c

**Files:**
- Modify: `ui/Shell.kt`, `agenda/AgendaScreen.kt`
- Test: în testele existente din `ui/` și `agenda/`

- „+” rămâne sub meniul Agendei deschis, ca pe site (`.nmenu` și `.afab` au amândouă `z-index: 12`; meniul vine mai târziu în pagină, deci îl acoperă). Test: `fabUnderOpenAgendaMenu`.
- Cardul „Exemplele sunt marcate” stă unde îl pune site-ul față de `toolsCard`; scoate comentariul `shortcut:` din `AgendaScreen.kt` (2d). Test: actualizează testul de ordine existent.

- [ ] **Step 1: Testele care pică · Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: „+” sub meniul deschis, cardul Exemple la locul lui"`

---

### Task 5: Proba pe emulator și capturile

**Files:**
- Modify: `.github/android-shots.sh`, `android/tools/ui.mjs` dacă trebuie, linia `git add` din `.github/workflows/android-native.yml`

După pașii din 2c (care rămân verzi, la fel ca poarta logcat), jobul `shots` mai face:
1. Meniul Agendei → „Abonamente”: verifică „Pe lună, în total” și totalul din datele de test.
2. „Bugetul lunii”: scrie un venit, confirmă, verifică „Rămân după abonamente și facturi” și, cu `node`, `bud.inc` pe disc.
3. „Următoarele 12 luni”: verifică foaia și o închide.
4. Fila Mai mult: verifică blocul „Banii mei”, îl atinge, atinge bula „Streaming” și verifică rândul Netflix; Înapoi → toate categoriile.
5. Meniul Agendei deschis: verifică că „+” nu e deasupra lui.

Capturile `money.png`, `forecast.png`, `banii.png` și `banii-cat.png` se pun pe `kotlin-shots` și se compară cu `android/docs/ref/2d/*.png`. Diferențele se trec în raport.

- [ ] **Step 1: Pașii și rularea** `gh workflow run android-native.yml --ref kotlin -f shots=true`
- [ ] **Step 2: Verificare.** Jobul e verde, iar capturile sunt aduse cu `git show origin/kotlin-shots:<nume>.png` și comparate.
- [ ] **Step 3: Commit:** `git commit -m "Kotlin CI: proba banilor pe emulator"`

---

## După 2d
- Capturile se trimit utilizatorului.
- Etapa 3: cont și sincronizare, memento-uri și FCM, widgetul, PIN-ul.
- De ținut minte pentru etapa 6: pe server e pornită lansarea gratuită, deci acum utilizatorii văd aplicația ca în Control (`S.pro = true`). Cardul „Mai mult cu Control” din 2c și rândurile „Instrumente” trebuie să urmeze configurația serverului.
