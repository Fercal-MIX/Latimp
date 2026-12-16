# LaTimp Kotlin, etapa 2b1: adăugarea, editarea și ștergerea termenelor — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Din aplicația Kotlin se pot adăuga, edita și șterge termene (cu „Anulează”), cu aceleași reguli de validare și același format al datelor ca site-ul, fără să se poată pierde datele preluate din aplicația veche.

**Architecture:** Regula de salvare a site-ului (`saveItem` cu toate suprascrierile ei) devine o funcție pură în `:core` (`ItemRules.save`), verificată cu oracol generat din JavaScript-ul site-ului, ca în 2a. `:app` primește butonul „+” cu meniul lui, foaia „Termen nou / Editează”, meniul „⋯” de pe card cu „Editează” și ștergerea cu „Anulează”. Toate salvările trec printr-un singur loc (`StateStore.save`), blocat cât timp preluarea datelor vechi nu s-a terminat.

**Tech Stack:** cel din 2a (Compose Material 3 `ModalBottomSheet`, `SnackbarHost`). Fără biblioteci noi.

**Spec:** `docs/superpowers/specs/2026-12-16-kotlin-native-android-design.md`. Etapa 2 e împărțită în: 2a (gata), **2b1** (acesta), **2b2** (acțiunea principală de pe card, „Amână”, „Am plătit”, istoricul de preț, lista de furnizori cu sigle, completarea din text, perioada de probă, calculul ITP), **2c** (căutare, calendar, filtre, insula). „Eveniment de viață” și „Din mesaj sau e-mail” intră la etapa 4 (Rezolvă) și etapa 3 (cont/AI); memento-urile per termen și documentele atașate intră la etapa 3.

## Global Constraints

- Toate constrângerile din etapa 1 și 2a rămân în vigoare: applicationId, `minSdk` 24, `targetSdk` 36, versiuni fixate exact, fără secrete, paleta din `src/parts/q1.html`, greutăți 800/700/400, fontul Jakarta, texte ro din `src/parts/*.html` și en din `i18n-en.js` copiate exact, `today` ca parametru în `:core`, compilare doar în GitHub Actions pe ramura `kotlin`.
- **Ordinea de construcție a site-ului** e cea din `src/build.sh` (q1, q2, q3a, q3b, q3c, …, q8a, q8b, q8h, q8i, q8j, q9y). O regulă se portează din **ultima** definiție sau suprascriere, nu din prima.
- Un termen salvat are exact cheile pe care le scrie site-ul pentru grupul și tipul lui (oracolul e sursa adevărului); câmpurile pe care Kotlin nu le cunoaște rămân neschimbate la editare.
- `id` nou: același format ca `uid()` din `q2.html`.
- **Nicio salvare cât timp `LegacyImport.needed()` e adevărat.** Butonul „+” și „Editează” sunt dezactivate până atunci, iar foaia nu se deschide. Textul afișat e unul existent pe site (de exemplu cel de încărcare), nu o formulare nouă.
- Ștergerea nu e definitivă până nu expiră „Anulează”: elementul șters stă în memorie până atunci, iar „Anulează” îl pune înapoi pe aceeași poziție, cu aceleași chei.
- Limitele planului gratuit (`FREE_ITEMS`, `FREE_CARS`) nu se aplică în 2b1, pentru că accesul îl decide serverul (etapa 6). Locul are comentariu `shortcut:`.
- `en`: „lei/an” se traduce „lei/year” (ca în `i18n-en.js`).

## Review Focus

1. **Salvare cât timp preluarea e în curs:** nu se poate scrie nimic, deci datele vechi rămân de preluat. Test în Task 3: `saveBlockedWhileImportPending`.
2. **Editarea unui termen cu câmpuri pe care Kotlin nu le știe** (de exemplu `att`, `hist`, `snz` scrise de site): după salvare cheile necunoscute sunt neschimbate. Test în Task 1: `editKeepsUnknownKeys`.
3. **„Anulează” după ștergere, apoi ieșire din aplicație:** termenul e la loc pe disc, pe aceeași poziție. Ștergerea fără „Anulează” e pe disc după expirare. Test în Task 4: `undoRestoresSamePosition`, `deleteCommitsAfterTimeout`.
4. **Date introduse greșit** (preț „abc”, nume doar din spații, dată lipsă, mașină nouă fără nume): același mesaj ca pe site, nimic salvat. Test în Task 1: `validationMatchesWebOracle`.
5. **Revenire în aplicație după o salvare:** starea din memorie nu e înlocuită de una mai veche de pe disc. Test în Task 3: `resumeRollsInMemoryState`.

---

### Task 1: Regula de salvare în `:core`, cu oracol din site

**Files:**
- Modify: `android/tools/web-fixtures.mjs` (scrie și `save-cases.json`)
- Create: `android/core/src/test/resources/web/save-cases.json` (generat)
- Create: `android/core/src/main/kotlin/ro/latimp/core/ItemRules.kt`
- Test: `android/core/src/test/kotlin/ro/latimp/core/ItemRulesTest.kt`

**Interfaces:**
- Consumes: `LtState`, `Agenda` (2a).
- Produces (în `ro.latimp.core`):
  - `object ItemRules`;
  - `fun draftNew(group: String, type: String?, today: LocalDate): JsonObject`: obiectul `cur` cu care se deschide foaia, ca `editItem` (cu suprascrierile) pentru opțiunile meniului „+”;
  - `sealed interface Saved { data class Ok(val state: JsonObject, val id: String) : Saved; data class Err(val message: String) : Saved }`;
  - `fun save(state: JsonObject, draft: JsonObject, today: LocalDate, newId: () -> String): Saved` ca lanțul final `saveItem` (`q3b` + suprascrierile din `q3c`, `q8a`, `q8b`, `q8h`, `q8i`, `q8j`). Include mașinile: `findCar`, crearea unei mașini noi în `cars`, `c.n` = numele mașinii. `Err.message` e cheia textului ro exact din `toast(...)`;
  - `fun remove(state: JsonObject, id: String): Pair<JsonObject, Pair<Int, JsonObject>?>` întoarce starea fără element, plus poziția și elementul, pentru „Anulează”;
  - `fun restore(state: JsonObject, pos: Int, item: JsonObject): JsonObject`;
  - `fun carsMigrate(state: JsonObject): JsonObject`, ca `carsMigrate` din `q3a.html`. `Agenda.roll` o cheamă acum, cum face site-ul.

- [ ] **Step 1: Oracolul.** `web-fixtures.mjs` evaluează lanțul final al lui `saveItem`/`editItem` în mediul fals construit în 2a.
  - `$` întoarce `undefined`, așa că `grab()` nu schimbă nimic.
  - `toast` reține mesajul. `save`, `closeSheet`, `render` și `openPlan` sunt goale.
  - `uid` dă id-uri fixe în ordine.
  - `S.pro = true`, ca limitele să nu se aplice.

  Scrie `{in:{state,cur}, out:{state}|{err}}` pentru cazuri care acoperă toate grupurile din meniul „+” și din foaie:
  - `sub` cu `c:"m"` și `c:"y"`, cu preț text „12,5” și „abc”;
  - `fac` cu furnizor și fără;
  - `auto` cu mașină existentă, cu mașină nouă după nume, cu mașină nouă fără nume și cu numele unei mașini existente scris altfel (`findCar` normalizează);
  - `per` de tipurile `zi`, `onom`, `anv`, `prog`, `conc`, `xa`, cu nume gol și cu „Special” (`sh`) bifat;
  - `casa`, `san`, `doc`, `tax`;
  - o editare a unui element existent care are chei necunoscute (`att`, `hist`, `snz`, `zz`);
  - dată lipsă și dată invalidă.

  Plus cazuri pentru `draftNew` cu fiecare opțiune din `ADDM` (`q8i.html`) și pentru `carsMigrate`.

Run: `node android/tools/web-fixtures.mjs && git status --short android/core/src/test/resources/web/`
Expected: apare `save-cases.json`; celelalte fișiere-oracol rămân neschimbate.

- [ ] **Step 2: Testele care pică**

```kotlin
@Test fun saveMatchesWebOracle()        // fiecare caz: Ok.state == out.state (ca JsonObject) sau Err.message == out.err
@Test fun validationMatchesWebOracle()  // subsetul cu err: același mesaj, starea intrată neschimbată
@Test fun editKeepsUnknownKeys()        // cazul cu att/hist/snz/zz: cheile rămân identice după save
@Test fun draftNewMatchesWebOracle()
@Test fun carsMigrateMatchesWebOracle()
@Test fun removeThenRestoreIsIdentity() { val (s2, rm) = ItemRules.remove(st, "a2"); assertEquals(st, ItemRules.restore(s2, rm!!.first, rm.second)) }
```

- [ ] **Step 3: Run — pică**
- [ ] **Step 4: `ItemRules.kt`.** `Agenda.roll` cheamă `carsMigrate` la început, iar oracolul `agenda-cases.json` se regenerează cu `carsMigrate` real în loc de cel gol.
- [ ] **Step 5: Run — trece** (toate testele din `:core` verzi, inclusiv cele din 2a după regenerare)
- [ ] **Step 6: Commit:** `git commit -m "Kotlin core: regula de salvare a termenelor și mașinile, cu oracol din site"`

---

### Task 2: Foaia „Termen nou / Editează”

**Files:**
- Create: `android/app/src/main/kotlin/ro/latimp/app/edit/EditSheet.kt`, `EditFields.kt` (câmpurile pe grup)
- Modify: șirurile ro și en
- Test: `android/app/src/test/kotlin/ro/latimp/app/edit/EditSheetTest.kt`

**Interfaces:**
- Consumes: `ItemRules.draftNew/save`, `Agenda` (titluri, tipuri).
- Produces: `@Composable fun EditSheet(state: JsonObject, draft: JsonObject, editing: Boolean, today: LocalDate, onSaved: (JsonObject) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit)`.

Ce arată, după `android/docs/ref/2b/10-add-*.png`, `11-add-*-bottom.png` (site-ul de acum):
- **Titlul**: „Termen nou” sau textul de editare al site-ului.
- **Grupurile**, ca pastile: Abonamente, Facturi, Auto, Casă, Sănătate, Documente, Taxe, Personal.
- **Tipurile grupului ales**, ca pastile, cu titlul de rând al site-ului („Ce factură?”, „Ce expiră?”, „Ce fel de dată?”).
- **Câmpurile pe grup**, cu etichetele și exemplele din câmpuri ale site-ului:
  - nume;
  - preț și „Se plătește” Lunar/Anual pentru `sub`;
  - suma și furnizorul unde există;
  - pentru Auto: mașinile ca pastile plus „+ Mașină nouă”;
  - data;
  - „Se repetă după” sau „Se repetă”, cu valorile site-ului;
  - „Special” pentru toate grupurile în afară de Abonamente (ca în q8i);
  - „Notă (opțional)”;
  - „Fără memento-uri pentru acest termen”.
- **Butoanele** „Salvează” și „Renunță”. La editare apare și „Șterge” (Task 4).

Nu intră în 2b1, iar foaia nu le arată:
- câmpul de completare din text („Ex.: RCA 12 martie 450 lei” / „Completează”);
- rândul de abonamente rapide (Netflix, Spotify, …) și „Sau alege din listă”;
- moneda;
- „E în perioada de probă gratuită”;
- „Unde găsesc abonamentele mele?”;
- cutia de memento, „Memento pentru acest termen” și „Documente atașate”;
- „Prima înmatriculare” cu „Calculează data”.

La Salvează, un `Err` afișează mesajul (Snackbar) și foaia rămâne deschisă. Un `Ok` închide foaia și cheamă `onSaved`.

- [ ] **Step 1: Testele care pică** (Robolectric, `qualifiers = "ro"`):
  - `subscriptionFieldsShown`;
  - `switchingGroupKeepsName`;
  - `invalidPriceShowsSiteMessage` („Completează numele și prețul”);
  - `newCarChipCreatesCar`;
  - `specialToggleShownExceptForSubscriptions`;
  - `savedItemHasSiteShape` (salvează un abonament și compară cu `ItemRules.save` pe același draft).
- [ ] **Step 2: Run — pică**
- [ ] **Step 3: Implementare.** Datele se aleg cu `DatePickerDialog` din Material 3, cu valoare `AAAA-LL-ZZ`.
- [ ] **Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: foaia Termen nou / Editează"`

---

### Task 3: Butonul „+”, meniul lui și salvarea sigură

**Files:**
- Create: `android/app/src/main/kotlin/ro/latimp/app/edit/AddMenu.kt`
- Modify: `AgendaScreen.kt` (FAB și „⋯” → „Editează”), `Shell.kt`, `MainActivity.kt`, `data/StateStore.kt`
- Test: `android/app/src/test/kotlin/ro/latimp/app/edit/AddMenuTest.kt`, `data/StateStoreTest.kt`

**Interfaces:**
- Produces:
  - `class AppState(store: StateStore, import: LegacyImport)` cu:
    - `val state: StateFlow<JsonObject>`;
    - `val canWrite: StateFlow<Boolean>`, fals cât timp `import.needed()`;
    - `fun commit(newState: JsonObject)`: salvează doar dacă `canWrite`, altfel aruncă `IllegalStateException`;
    - `fun onResume(today: LocalDate)`: rulează `Agenda.roll` pe starea din memorie, nu pe cea de pe disc, și salvează doar dacă s-a schimbat.
  - `MainActivity` folosește `AppState` în loc de apelurile directe la `StateStore`.
- „+” e un buton rotund jos-dreapta, cu `contentDescription` „Adaugă un termen”. Meniul are opțiunile din `ADDM` (`q8i.html`): Abonament, Factură, Mașină, Zi de naștere, Altceva, cu pictogramele lor. Fiecare deschide `EditSheet` cu `ItemRules.draftNew`. „Eveniment de viață” și „Din mesaj sau e-mail” nu apar în 2b1.
- „+” alunecă afară la derulare în jos și revine la derulare în sus, ca pe site.
- „⋯” de pe card deschide un meniu. În 2b1 are doar „Editează”; „Amână” vine în 2b2.

- [ ] **Step 1: Testele care pică:**
  - `saveBlockedWhileImportPending`: `canWrite` e fals, iar `commit` aruncă excepție și nu scrie fișierul;
  - `resumeRollsInMemoryState`: după un `commit` neterminat pe disc (simulat), `onResume` nu întoarce starea veche;
  - `plusMenuHasFiveSiteOptions`;
  - `plusDisabledWhileImportPending`;
  - `moreMenuEditOpensSheet`.
- [ ] **Step 2: Run — pică**
- [ ] **Step 3: Implementare**
- [ ] **Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: butonul +, meniul ⋯ și salvarea doar după preluare"`

---

### Task 4: Ștergerea cu „Anulează”

**Files:**
- Modify: `EditSheet.kt` (butonul „Șterge” cu confirmarea în doi pași a site-ului, din `delItem` final), `AgendaScreen.kt`/`Shell.kt` (Snackbar „Șters” + „Anulează”)
- Test: `android/app/src/test/kotlin/ro/latimp/app/edit/DeleteUndoTest.kt`

**Interfaces:**
- Consumes: `ItemRules.remove/restore`, `AppState.commit`.
- Durata și textele vin din `undoToast` (`q8h.html`) și din `delItem` final (`q8h.html`/`q8l.html`). Cardul dispare cu o estompare (`fadeOut`), fără particule, iar la animații reduse dispare instant.

- [ ] **Step 1: Testele care pică:**
  - `deleteNeedsSecondTap`;
  - `undoRestoresSamePosition`: termenul revine pe aceeași poziție în `items`, iar starea de pe disc e identică cu cea dinainte;
  - `deleteCommitsAfterTimeout`: după durata site-ului, fără „Anulează”, termenul nu mai e pe disc.
- [ ] **Step 2: Run — pică**
- [ ] **Step 3: Implementare**
- [ ] **Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: ștergerea cu Anulează"`

---

### Task 5: Proba pe emulator și capturi

**Files:**
- Modify: `.github/android-shots.sh`

Jobul `shots` adaugă, după preluare, pașii de mai jos cu `adb shell input` și coordonatele obținute din `uiautomator dump` după `contentDescription`/text:
1. Atinge „+”, apoi „Abonament”.
2. Scrie „Proba” la nume și „9” la preț, apoi atinge „Salvează”.
3. Oprește aplicația (`force-stop`) și o pornește din nou.
4. Verifică faptul că `files/buzunar.v2.json` conține „Proba”. Pasul pică dacă nu.

Capturile `add-menu.png`, `add-sheet.png`, `after-save.png`, `edit-sheet.png` (din „⋯” → „Editează”) și `undo.png` se pun pe `kotlin-shots`.

- [ ] **Step 1: Pașii în script și rularea** `gh workflow run android-native.yml --ref kotlin -f shots=true`
- [ ] **Step 2: Verificare.** Pasul e verde, iar capturile sunt aduse și comparate cu `android/docs/ref/2b/*.png`. Diferențele rămase se trec în raport.
- [ ] **Step 3: Commit:** `git commit -m "Kotlin CI: proba de adăugare pe emulator"`

---

## După 2b1
- Capturile se trimit utilizatorului.
- Se scrie planul 2b2 (acțiunea principală de pe card, „Amână”, „Am plătit” și istoricul de preț, furnizorii cu sigle, completarea din text, perioada de probă, calculul ITP, moneda).
