# LaTimp Kotlin, etapa 2a: Agenda în citire, stocarea și preluarea datelor — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Aplicația Kotlin își păstrează starea pe telefon, preia la prima pornire datele aplicației Capacitor de pe același telefon și arată Agenda (inelul cu următorul termen, „Ce urmează” și lista pe luni) cu aceleași reguli de date ca site-ul.

**Architecture:** Regulile Agendei (zile rămase, reînnoirea automată a datelor, severitate, titluri, cost lunar, ordine) intră în `:core`, verificate cu oracole generate din JavaScript-ul site-ului, ca în etapa 1. `:app` primește un `StateStore` (fișier JSON atomic în spațiul privat) și un `LegacyImport` care citește `localStorage` al vechii aplicații dintr-un WebView invizibil pe aceeași origine (`https://localhost`). Ecranul Agendă e Compose, doar citire.

**Tech Stack:** cel din etapa 1, plus `com.android.tools:desugar_jdk_libs` 2.1.5 (pentru `java.time` pe API 24), `androidx.webkit:webkit` 1.14.0 (`WebViewAssetLoader`), `androidx.core:core-ktx` 1.16.0 (`AtomicFile`). Fontul Plus Jakarta Sans e convertit local din `fonts/plus-jakarta-sans.woff` cu fontTools (instalat în mediu).

**Spec:** `docs/superpowers/specs/2026-12-16-kotlin-native-android-design.md`. Etapa 2 din „Ordinea de lucru” se împarte în trei planuri: **2a** (acesta: citire, stocare, preluare), **2b** (adăugare, editare, acțiunile cardului, ștergerea cu Anulează), **2c** (căutare, calendar, filtre, insula de sus). Etapa 1: `docs/superpowers/plans/2026-12-16-kotlin-etapa-1-fundatie.md`.

**Abatere de la spec, de aprobat de utilizator:** specul prevedea preluarea datelor prin „versiunea-punte” (o ultimă actualizare OTA Capacitor) cu fereastra web invizibilă ca rezervă. Planul folosește doar fereastra web invizibilă, pentru că aplicația Kotlin are același pachet și același dosar de date ca aplicația Capacitor, deci citește aceeași memorie a WebView-ului. Task 3 dovedește asta pe emulator, instalând aplicația Capacitor reală și apoi aplicația Kotlin peste ea. Dacă proba pică, revenim la versiunea-punte.

## Global Constraints

- Toate constrângerile din „Global Constraints” ale etapei 1 rămân în vigoare (applicationId, `minSdk` 24, `targetSdk` 36, `versionCode`, versiuni fixate exact, fără secrete, backup oprit, paleta din `src/parts/q1.html`, greutăți 800/700/400, texte ro și en, compilare doar în GitHub Actions pe ramura `kotlin`).
- Starea rămâne un `JsonObject` cu formatul site-ului (`LtState`); nicio funcție nouă nu scrie câmpuri pe care site-ul nu le cunoaște, cu excepția fișierelor proprii ale aplicației Kotlin.
- Data de azi se dă mereu ca parametru (`today: LocalDate`) în `:core`; nicio regulă din `:core` nu citește ceasul.
- Fișierul stării: `filesDir/buzunar.v2.json`. Preluarea: `filesDir/legacy-localstorage.json` (toate cheile vechi, neschimbate) și `filesDir/legacy-import.done` (marcaj). Datele vechi din WebView nu se șterg niciodată în această etapă.
- Originea vechii aplicații: `https://localhost` (Capacitor 7, `androidScheme` implicit `https`, `hostname` implicit `localhost`).
- Textele afișate vin din `src/parts/*.html` (ro) și `i18n-en.js` (en), copiate exact. Nicio formulare nouă.
- Fontul: Plus Jakarta Sans, trei fișiere statice (400, 700, 800) generate din `fonts/plus-jakarta-sans.woff`; nu se adaugă fonturi descărcate.

## Review Focus

1. **Termen recurent rămas în urmă de mai mulți ani** (abonament anual cu data din 2023): `roll` îl aduce la prima dată ≥ azi, păstrând ziua de ancorare (31 → 28/29 februarie → 31 martie). Test în Task 1: `rollMatchesWebOracle` (oracolul conține cazul).
2. **Element cu dată invalidă sau lipsă** (`"d":""`, `"d":"2026-02-30"`): nu e mutat de `roll`, nu blochează lista, nu apare în inel. Test în Task 1: `invalidDatesAreSkipped`; în Task 5: `agendaShowsWithInvalidItem`.
3. **Fișier de stare stricat sau scris pe jumătate** (oprire în timpul scrierii): aplicația pornește cu ultima versiune bună, nu cu agenda goală. Test în Task 2: `corruptFileKeepsPreviousGood` (scriere atomică cu `AtomicFile`).
4. **Prima pornire fără aplicație veche** (instalare nouă): preluarea nu găsește nimic, marchează gata și nu mai încearcă la fiecare pornire. Test în Task 2: `emptyLegacyMarksDone`.
5. **Preluare întreruptă** (aplicația închisă înainte de marcaj): la pornirea următoare preluarea se reia și nu dublează și nu șterge nimic. Test în Task 2: `importIsIdempotent`.

---

### Task 1: Regulile Agendei în `:core`, verificate cu oracol din site

**Files:**
- Modify: `android/tools/web-fixtures.mjs` (scrie în plus `agenda-cases.json`)
- Create: `android/core/src/test/resources/web/agenda-cases.json` (generat)
- Create: `android/core/src/main/kotlin/ro/latimp/core/Agenda.kt`
- Test: `android/core/src/test/kotlin/ro/latimp/core/AgendaTest.kt`
- Modify: `android/app/build.gradle.kts`, `android/gradle/libs.versions.toml` (desugaring pentru `java.time` pe API 24)

**Interfaces:**
- Consumes: `LtState` (etapa 1).
- Produces (în `ro.latimp.core`):
  - `object Agenda`
  - `fun okDate(s: String?): Boolean`, cu aceeași regulă ca `okDate` din `q2.html` (format `AAAA-LL-ZZ` și dată reală).
  - `fun left(d: String, today: LocalDate): Int`, adică zilele până la `d`, negativ în trecut.
  - `fun addMonths(d: LocalDate, n: Int, anchorDay: Int): LocalDate`, adică `addM` din `q2.html`. `anchorDay = 0` înseamnă ziua lui `d`.
  - `fun roll(state: JsonObject, today: LocalDate): JsonObject`, adică `roll()` din `q3a.html`, fără `carsMigrate` (mașinile vin în 2b). Întoarce o stare nouă, în care se schimbă doar câmpurile `d` mutate.
  - `fun maxT(state: JsonObject): Int`, adică `maxT` din `q3a.html`.
  - `enum class Sev { D, WA, NONE }` și `fun sev(n: Int, maxT: Int): Sev`.
  - `fun title(x: JsonObject, names: Map<String, String>): String`, adică `ttl` din `q3a.html`. `names` e harta `TYN`, ro sau en.
  - `fun monthly(x: JsonObject): Double`, adică `mon` din `q2.html`.
  - `fun sorted(items: List<JsonObject>, today: LocalDate): List<JsonObject>`, crescător după `left`, stabil. Elementele cu dată invalidă ajung la sfârșit.
  - `data class Status(val kind: Kind, val n: Int)`, cu `enum class Kind { PASSED, EXPIRED, SOON, LATER }`, și `fun status(x: JsonObject, today: LocalDate, maxT: Int): Status`. Ramurile sunt cele din `stat()` din `q3a.html`: `PASSED` = „a trecut de” (`g=="per"`, n<0), `EXPIRED` = „expirat de” (n<0), `SOON` = n ≤ maxT, `LATER` în rest.

- [ ] **Step 1: Oracolul**

`web-fixtures.mjs` extrage din `src/parts/q2.html` funcțiile `pd`, `fmt`, `addM`, `mon`, `okDate`, `left` (cu `LFC` și `DAY`), iar din `src/parts/q3a.html` funcțiile `roll`, `maxT`, `sev`, `ttl` și constanta `TYN`. Le evaluează cu `S` și `td` înlocuite: `td` întoarce `2026-12-16`, iar `carsMigrate` e o funcție goală. Scrie `agenda-cases.json` cu `{today, tyn, states:[{in, rolled, rows:[{id,left,sev,title,monthly}] }]}` pentru stările de mai jos.
- Cazurile de date: abonament lunar `d` 2026-01-31 cu `ad` 31; anual `c:"y"` `d` 2023-03-10; `auto:true` cu `rep` 24 `d` 2024-12-20; `g:"auto"` cu `rep` 12 `d` 2026-12-01, fără `auto`, deci nu se mută; `g:"per"` cu `d` 2026-12-15, deci trecut; elemente cu `d` `""`, `"2026-02-30"` și fără `d`.
- Cazurile de prag: `nt.d` 1, 7 și lipsă.
- Cazurile de titlu: `t` `itp` cu `n` „Dacia”; `t` `xa` cu `n`; `g:"per"` fără `n`.

Run: `node android/tools/web-fixtures.mjs && git status --short android/core/src/test/resources/web/`
Expected: apare `agenda-cases.json`; `fresh.json`, `mig-cases.json` și `family.json` rămân neschimbate.

- [ ] **Step 2: Testele care pică**

```kotlin
private val fx = Json.parseToJsonElement(javaClass.getResource("/web/agenda-cases.json")!!.readText()).jsonObject
private val today = LocalDate.parse(fx["today"]!!.jsonPrimitive.content)
private val tyn = fx["tyn"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content }
@Test fun rollMatchesWebOracle() = fx["states"]!!.jsonArray.forEach { c -> val o = c.jsonObject
  assertEquals(o["rolled"], Agenda.roll(o["in"]!!.jsonObject, today)) }
@Test fun rowsMatchWebOracle() = fx["states"]!!.jsonArray.forEach { c -> val o = c.jsonObject
  val st = Agenda.roll(o["in"]!!.jsonObject, today); val mt = Agenda.maxT(st)
  o["rows"]!!.jsonArray.map { it.jsonObject }.forEach { r -> val x = st["items"]!!.jsonArray.first { it.jsonObject["id"] == r["id"] }.jsonObject
    if (Agenda.okDate(x["d"]?.jsonPrimitive?.contentOrNull)) {
      assertEquals(r["left"]!!.jsonPrimitive.int, Agenda.left(x["d"]!!.jsonPrimitive.content, today))
      assertEquals(r["sev"]!!.jsonPrimitive.content, Agenda.sev(Agenda.left(x["d"]!!.jsonPrimitive.content, today), mt).name.lowercase().let { if (it == "none") "" else it }) }
    assertEquals(r["title"]!!.jsonPrimitive.content, Agenda.title(x, tyn))
    if (x["g"]?.jsonPrimitive?.content == "sub") assertEquals(r["monthly"]!!.jsonPrimitive.double, Agenda.monthly(x), 1e-9) } }
@Test fun invalidDatesAreSkipped() { val s = buildJsonObject { putJsonArray("items") { addJsonObject { put("id","a"); put("g","sub"); put("d","2026-02-30") }; addJsonObject { put("id","b"); put("g","sub"); put("d","2026-12-20") } } }
  assertEquals(listOf("b","a"), Agenda.sorted(s["items"]!!.jsonArray.map { it.jsonObject }, LocalDate.of(2026,12,16)).map { it["id"]!!.jsonPrimitive.content }) }
@Test fun statusBranches() { val t = LocalDate.of(2026,12,16)
  fun x(g: String, d: String) = buildJsonObject { put("g", g); put("d", d) }
  assertEquals(Agenda.Status(Agenda.Kind.PASSED, 1), Agenda.status(x("per","2026-12-15"), t, 7))
  assertEquals(Agenda.Status(Agenda.Kind.EXPIRED, 2), Agenda.status(x("auto","2026-12-14"), t, 7))
  assertEquals(Agenda.Status(Agenda.Kind.SOON, 0), Agenda.status(x("sub","2026-12-16"), t, 7))
  assertEquals(Agenda.Status(Agenda.Kind.LATER, 8), Agenda.status(x("sub","2026-12-24"), t, 7)) }
```

- [ ] **Step 3: Run — pică** (Expected: `AgendaTest` FAIL, `Agenda` nedefinit)

- [ ] **Step 4: `Agenda.kt`** cu `java.time.LocalDate` și `ChronoUnit.DAYS`. În `:app`: `isCoreLibraryDesugaringEnabled = true` și `coreLibraryDesugaring(libs.desugar.jdk.libs)`, ca `java.time` să meargă pe API 24.

- [ ] **Step 5: Run — trece** (Expected: `AgendaTest` 4/4 PASS și toate testele din etapa 1 verzi)

- [ ] **Step 6: Commit** — `git commit -m "Kotlin core: regulile Agendei, verificate cu oracol din q2/q3a"`

---

### Task 2: Stocarea pe telefon și preluarea datelor vechi

**Files:**
- Create: `android/app/src/main/kotlin/ro/latimp/app/data/StateStore.kt`
- Create: `android/app/src/main/kotlin/ro/latimp/app/data/LegacyImport.kt`
- Test: `android/app/src/test/kotlin/ro/latimp/app/data/StateStoreTest.kt`, `android/app/src/test/kotlin/ro/latimp/app/data/LegacyImportTest.kt` (Robolectric, `@Config(sdk = [35])`)

**Interfaces:**
- Consumes: `LtState.parse/encode/migrate/fresh/KEY`.
- Produces:
  - `class StateStore(dir: File)`:
    - `fun load(): JsonObject` întoarce `LtState.migrate(...)` din `buzunar.v2.json`, sau `LtState.fresh()` dacă fișierul lipsește;
    - `fun save(s: JsonObject)` scrie atomic cu `androidx.core.util.AtomicFile`;
    - `fun exists(): Boolean`.
  - `class LegacyImport(dir: File, store: StateStore)`:
    - `fun needed(): Boolean` = marcajul `legacy-import.done` lipsește;
    - `fun apply(dump: Map<String, String>)` scrie `legacy-localstorage.json` cu toate cheile, apoi, dacă `dump` are `buzunar.v2` și starea Kotlin nu există încă, o salvează în `StateStore`, apoi scrie marcajul;
    - `suspend fun readWebStorage(context: Context): Map<String, String>?` deschide un `WebView` invizibil cu `WebViewAssetLoader` pe domeniul `localhost` (o pagină goală servită din `assets/legacy/blank.html`), rulează `JSON.stringify(Object.fromEntries(Object.entries(localStorage)))` cu `evaluateJavascript` și întoarce harta. Întoarce `null` la eroare sau după 5 secunde.
  - `MainActivity`: la pornire, dacă `needed()`, rulează `readWebStorage` → `apply(it ?: emptyMap())` înainte de primul `load()`. În timp ce rulează se afișează doar fundalul.

- [ ] **Step 1: Testele care pică**

```kotlin
@Test fun loadWithoutFileGivesFresh() = assertEquals(LtState.fresh(), StateStore(tmp).load())
@Test fun saveThenLoadRoundTrips() { val s = LtState.parse("""{"items":[{"id":"a","g":"sub","d":"2026-12-20","zz":1}]}""")
  StateStore(tmp).save(s); assertEquals(LtState.migrate(s), StateStore(tmp).load()) }
@Test fun corruptFileKeepsPreviousGood() { val st = StateStore(tmp); st.save(LtState.parse("""{"items":[{"id":"ok"}]}"""))
  File(tmp, "buzunar.v2.json.new").writeText("{rupt")  // AtomicFile: o scriere neterminată
  assertEquals("ok", StateStore(tmp).load()["items"]!!.jsonArray[0].jsonObject["id"]!!.jsonPrimitive.content) }
@Test fun emptyLegacyMarksDone() { val li = LegacyImport(tmp, StateStore(tmp)); li.apply(emptyMap())
  assertFalse(li.needed()); assertFalse(StateStore(tmp).exists()) }
@Test fun legacyStateIsAdoptedOnce() { val li = LegacyImport(tmp, StateStore(tmp))
  li.apply(mapOf("buzunar.v2" to """{"items":[{"id":"n","n":"Netflix"}]}""", "sb-x-auth-token" to "t"))
  assertEquals("Netflix", StateStore(tmp).load()["items"]!!.jsonArray[0].jsonObject["n"]!!.jsonPrimitive.content)
  assertEquals("t", Json.parseToJsonElement(File(tmp, "legacy-localstorage.json").readText()).jsonObject["sb-x-auth-token"]!!.jsonPrimitive.content) }
@Test fun importIsIdempotent() { val st = StateStore(tmp); st.save(LtState.parse("""{"items":[{"id":"nou"}]}"""))
  LegacyImport(tmp, st).apply(mapOf("buzunar.v2" to """{"items":[{"id":"vechi"}]}"""))
  assertEquals("nou", st.load()["items"]!!.jsonArray[0].jsonObject["id"]!!.jsonPrimitive.content) }
```

`tmp` e un `TemporaryFolder` nou pentru fiecare test.

- [ ] **Step 2: Run — pică**

- [ ] **Step 3: `StateStore.kt`, `LegacyImport.kt`, `assets/legacy/blank.html` (`<!doctype html><title></title>`) și apelul din `MainActivity`**

- [ ] **Step 4: Run — trece** (Expected: 6/6 PASS)

- [ ] **Step 5: Commit** — `git commit -m "Kotlin app: starea pe telefon și preluarea datelor din aplicația veche"`

---

### Task 3: Proba de preluare pe emulator, cu aplicația Capacitor reală

**Files:**
- Create: `android/tools/seed-webview.mjs`
- Modify: `.github/android-shots.sh`, `.github/workflows/android-native.yml` (jobul `shots`)

**Interfaces:**
- Consumes: APK-ul Kotlin din jobul de build și `latimp.apk` (aplicația Capacitor de test, semnată cu `mobile/debug.keystore`) din versiunea `ota-latest` a depozitului.
- Produces: în jobul `shots`, fișierele `import.json`, cu conținutul lui `files/buzunar.v2.json` după preluare (prin `adb shell run-as ro.latimp.app cat files/buzunar.v2.json`), și `import.png`, captura Agendei după preluare, ambele împinse pe ramura `kotlin-shots` lângă celelalte capturi.

- [ ] **Step 1: Scriptul de semănare** `seed-webview.mjs <port>`:
  1. Se conectează cu `WebSocket`-ul din Node la DevTools-ul WebView-ului aplicației Capacitor. Înainte, scriptul shell face `adb forward tcp:<port> localabstract:webview_devtools_remote_<pid>`.
  2. Scrie `localStorage.setItem("buzunar.v2", <stare cu 2 elemente: Netflix lunar 40, ITP Dacia rep 24>)` și o cheie `latimp.proba` = `"1"`.
  3. Recitește starea și o afișează pe ieșire.

- [ ] **Step 2: Jobul `shots`** se modifică așa:
  1. `gh release download ota-latest -p latimp.apk`, apoi `adb install latimp.apk` și pornirea aplicației Capacitor.
  2. Așteaptă WebView-ul, rulează `seed-webview.mjs`, apoi `adb shell am force-stop ro.latimp.app`.
  3. `adb install -r` cu APK-ul Kotlin (actualizare, aceeași cheie), pornire, așteptare 8 secunde.
  4. Salvează `import.json` și `import.png`.
  5. Pasul pică dacă `import.json` nu conține „Netflix”.

  Dacă `latimp.apk` nu e depanabil, adică WebView-ul nu expune DevTools, sarcina se oprește cu BLOCKED și raportul spune asta. Nu se construiește aplicația Capacitor în acest job.

- [ ] **Step 3: Run**

Run: `gh workflow run android-native.yml --ref kotlin -f shots=true`, apoi `git fetch origin kotlin-shots && git show origin/kotlin-shots:import.json`.
Expected: `import.json` conține „Netflix” și „Dacia”, iar `import.png` arată Agenda cu cele două termene după Task 5. Până atunci captura arată ecranul din etapa 1, iar dovada e doar fișierul.

- [ ] **Step 4: Commit** — `git commit -m "Kotlin CI: proba de preluare peste aplicația Capacitor reală"`

---

### Task 4: Fontul Plus Jakarta Sans și bara de file accesibilă

**Files:**
- Create: `android/tools/fonts.py`, `android/app/src/main/res/font/jakarta_400.ttf`, `jakarta_700.ttf`, `jakarta_800.ttf` (generate de script)
- Modify: `android/app/src/main/kotlin/ro/latimp/app/ui/Theme.kt`, `Shell.kt`
- Test: `android/app/src/test/kotlin/ro/latimp/app/ShellTest.kt`, `ThemeTest.kt`

**Interfaces:**
- Produces: `val Jakarta: FontFamily` (400, 700, 800) folosit de toate stilurile din `Typography`. Rândul de file are `Modifier.selectableGroup()`.

- [ ] **Step 1: Testele care pică**

```kotlin
@Test fun typographyUsesJakarta() = listOf(LtTypography.headlineLarge, LtTypography.bodyLarge, LtTypography.labelMedium).forEach { assertEquals(Jakarta, it.fontFamily) }
@Test fun tabRowIsSelectableGroup() { rule.setContent { LtTheme { Shell() } }
  rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)).assertExists() }
```

(`LtTypography` e numele public al obiectului `Typography` din `Theme.kt`; se redenumește dacă acum are alt nume.)

- [ ] **Step 2: Run — pică**

- [ ] **Step 3: `fonts.py`** cu `fontTools.varLib.instancer`. Dacă fișierul `.woff` e un font variabil, se instanțiază `wght` = 400, 700 și 800. Dacă e static, se salvează ca `.ttf` și se raportează ce greutăți există. Apoi rulează local, fișierele `.ttf` se pun în repo, iar `Theme.kt` și `Shell.kt` se modifică.

Run: `python3 android/tools/fonts.py fonts/plus-jakarta-sans.woff android/app/src/main/res/font`
Expected: trei fișiere `.ttf`, fiecare sub 200 KB.

- [ ] **Step 4: Run CI — trece** (Expected: `ThemeTest` și `ShellTest` verzi)

- [ ] **Step 5: Commit** — `git commit -m "Kotlin app: fontul Plus Jakarta Sans și bara de file ca grup selectabil"`

---

### Task 5: Ecranul Agendă (doar citire)

**Files:**
- Create: `android/app/src/main/kotlin/ro/latimp/app/agenda/AgendaScreen.kt`
- Create: `android/app/src/main/kotlin/ro/latimp/app/agenda/AgendaTexts.kt` (formatarea zilelor, a statusului și a lunilor, ro și en)
- Modify: `Shell.kt` (fila Agenda arată `AgendaScreen`), `MainActivity.kt` (trimite starea), `res/values/strings.xml`, `res/values-en/strings.xml`
- Test: `android/app/src/test/kotlin/ro/latimp/app/agenda/AgendaScreenTest.kt`

**Interfaces:**
- Consumes: `Agenda.*` (Task 1), `StateStore.load()` (Task 2), `Jakarta` (Task 4).
- Produces: `@Composable fun AgendaScreen(state: JsonObject, today: LocalDate)`, unde starea e deja trecută prin `Agenda.roll`. `MainActivity` apelează `roll` și salvează dacă s-a schimbat ceva. Cu `Locale` ro sau en după sistem.

Ce arată, în ordine, după referința `android/docs/ref/ref-agenda-zi.png` și `ref-agenda-noapte.png` (capturi ale aplicației de acum, generate cu `android/docs/ref/refshots.py`):
1. **Subtitlul** „Termene, plăți și zile importante”.
2. **Inelul.** Cartonașul verde (degradeu `--ha1` → `--ha2`) are în stânga un cerc cu numărul de zile până la primul element din `Agenda.sorted` cu `left ≥ 0` și „zi”/„zile” sub el. În dreapta stau „Următorul termen”, titlul și data scurtă („17 dec.”). Textele și variantele (agendă goală, „A expirat ceva”) se copiază din `agenda()` din `src/parts/q3a.html` și din inelul din `src/parts/q8k.html`/`q9v.html`.
3. **„Ce urmează”.** Un rând derulabil orizontal, cu următoarele elemente după cel din inel, câte unul pe cartonaș: număr de zile, „zile”, titlu, data scurtă. Numărul de cartonașe e cel din `q9v.html`.
4. **Lista pe luni.** Antetul lunii e numele lunii cu majusculă, plus anul dacă diferă de anul curent (`mlab` din `q3a.html`). Fiecare card are:
   - foaia de calendar cu luna prescurtată și ziua, colorată după `Agenda.sev`: `D` roșu `--bd`, `WA` teracotă, `NONE` neutru;
   - titlul;
   - prețul pentru abonamente („40 lei/lună”, „120 lei/an”);
   - etichetele „exemplu” (`ex`), „Auto” sau tipul (`TYN`) pentru `per`;
   - rândul de status după `Agenda.status`, cu textele din `stat()`.
   Butoanele cardului, „⋯”, căutarea, Listă/Calendar, Filtre și „+” nu intră aici, ci în 2b și 2c.
5. Agenda goală arată doar inelul în varianta goală.

- [ ] **Step 1: Testele care pică**

Starea de test e cea din `refshots.py`, cu `today` = 2026-12-16: Netflix +5, Spotify +7, ITP Dacia +29, Ana +11 (zi de naștere, `auto`), iCloud anual −2 (după `roll` ajunge la 2027-12-14), Dentist +1, RCA Dacia +60.

```kotlin
@Test fun heroShowsNextDeadline() { show(); rule.onNodeWithTag("hero").assertTextContains("Dentist").assertTextContains("1") }
@Test fun upNextFollowsHero() { show(); rule.onAllNodesWithTag("next").onFirst().assertTextContains("Netflix") }
@Test fun monthHeadersAndYear() { show(); rule.onNodeWithText("Decembrie").assertExists(); rule.onNodeWithText("Ianuarie 2027").assertExists() }
@Test fun subscriptionPriceAndStatus() { show(); rule.onNodeWithTag("card_a1").assertTextContains("40 lei/lună").assertTextContains("se reînnoiește în 5 zile") }
@Test fun agendaShowsWithInvalidItem() { show(extra = """{"id":"z","g":"sub","n":"Rupt","d":"2026-02-30"}"""); rule.onNodeWithTag("hero").assertTextContains("Dentist") }
@Test fun emptyAgenda() { show(items = "[]"); rule.onNodeWithText("Nimic programat").assertExists() }
```

`show()` pune `AgendaScreen` în `LtTheme` cu `@Config(qualifiers = "ro")`. Cardurile au `testTag("card_<id>")`, inelul `"hero"`, iar cartonașele din „Ce urmează” `"next"`.

- [ ] **Step 2: Run — pică**

- [ ] **Step 3: `AgendaScreen.kt`, `AgendaTexts.kt`, șirurile ro și en (din `i18n-en.js`), legarea în `Shell` și `MainActivity`**

- [ ] **Step 4: Run — trece** (Expected: `AgendaScreenTest` 6/6 PASS și tot restul verde)

- [ ] **Step 5: Capturi și comparație**

Run: `gh workflow run android-native.yml --ref kotlin -f shots=true`. Aduceți `zi.png`, `noapte.png` și `import.png` de pe `kotlin-shots`.
Expected: Agenda din `import.png` (datele preluate din aplicația Capacitor) și ecranul principal seamănă cu `android/docs/ref/ref-agenda-*.png` în ordine, culori, font și texte. Diferențele de mărime sau spațiere se trec în raport, nu se lasă neexplicate.

- [ ] **Step 6: Commit** — `git commit -m "Kotlin app: ecranul Agendă, doar citire"`

---

## După etapa 2a

- Se trimit utilizatorului capturile `import.png`, `zi.png` și `noapte.png`, alături de referință.
- Se scrie planul 2b (adăugare, editare, acțiunile cardului, ștergerea cu Anulează, mașinile și `carsMigrate`, eticheta „memento doar în aplicație” rămâne pentru etapa 3).
