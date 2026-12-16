# LaTimp Kotlin, etapa 1: fundația — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Proiectul Kotlin din `android/` se compilează în GitHub Actions, citește și scrie starea în exact formatul site-ului, criptează Familia identic cu site-ul și pornește cu tema LaTimp și cele trei file goale.

**Architecture:** Două module Gradle. `:core` e Kotlin JVM simplu (starea ca arbore JSON + criptare), `:app` e aplicația Compose. Starea rămâne un `JsonObject` (kotlinx.serialization), cu accesori tipizați doar unde e nevoie, deci câmpurile necunoscute se păstrează de la sine. Fișierele-oracol de compatibilitate sunt generate din codul real al site-ului cu un script Node.

**Tech Stack:** Gradle 8.13 (fără wrapper, prin `gradle/actions/setup-gradle`), AGP 8.11.1, Kotlin 2.2.0, Compose BOM 2025.07.00, activity-compose 1.10.1, kotlinx-serialization-json 1.9.0, JUnit 4.13.2, Robolectric 4.15.1, JDK 21.

**Spec:** `docs/superpowers/specs/2026-12-16-kotlin-native-android-design.md` (etapa 1 din „Ordinea de lucru”). Etapele 2–8 primesc planuri separate, fiecare scris după ce etapa anterioară e gata.

## Global Constraints

- `applicationId` = `ro.latimp.app`; `namespace` = `ro.latimp.app` (app) și `ro.latimp.core` (core).
- `minSdk` = 24 (cât are azi aplicația Capacitor; specul spune 23 din greșeală, se corectează acolo), `compileSdk` = `targetSdk` = 36 (Google Play cere API 36 din 31 august 2026).
- `versionCode` = 10000 + `github.run_number`, `versionName` = `2.0.0-dev` (peste orice versiune Capacitor: acelea sunt run number + 100).
- Toate versiunile de biblioteci sunt fixate exact în `android/gradle/libs.versions.toml`. Dacă una nu se găsește în Maven la prima rulare, se trece la cea mai apropiată existentă și se notează în commit.
- Fără secrete în cod. În etapa 1 doar build de depanare (debug), semnat cu `mobile/debug.keystore`.
- `android:allowBackup="false"`, `android:fullBackupContent="false"`, `android:dataExtractionRules="@xml/lt_data_rules"` (fișierul se copiază din `mobile/native/res/xml/lt_data_rules.xml`).
- Paleta (sursa: jetoanele CSS din `src/parts/q1.html` rândurile 5-9, deschis / închis): --bg `#f4f2ea`/`#0e110b`, --card `#fff`/`#181c13`, --tx `#1b1f16`/`#f0f1e8`, --mu `#646a58`/`#a4a995`, --ln `#e4e0d1`/`#272b1f`, --a1 (primar) `#17664a`/`#74d3a3`, --a2 `#b03d0b`/`#f29a6e`, --on `#fff`/`#0e110b`, --bd `#c8261f`/`#ff7b72`, --wn `#a35400`/`#f2a950`, --ok `#167a4a`/`#5fd39a`; `#11523a`/`#1c7752` sunt doar capetele degradeului (--ha1/--ha2), nu accentul. Greutăți de text: 800 titluri mari și cifre, 700 titluri de rând și butoane, 400 text.
- Textele noi au variantă ro și en. În etapa 1 sunt doar cele trei nume de file: Agendă / Agenda, Timp liber / Free time, Mai mult / More.
- Starea locală a site-ului: cheia `buzunar.v2`. Criptarea Familiei: PBKDF2-SHA-256, 120000 iterații, sare `buzunar-fam-k1` (cheie AES-GCM 256), sare `buzunar-fam-h1` (amprentă 256 biți, hex mic), IV 12 octeți în fața textului criptat, totul în Base64 standard; codul se normalizează cu `toUpperCase()` și păstrarea doar a `A-Z0-9`.
- Nu se compilează local (mediul nu are rețea pentru Maven): orice „Run” de mai jos înseamnă push pe ramura de lucru și citirea rulării cu `gh run watch`/`gh run view --log-failed`.

## Review Focus

1. **Stare cu câmpuri noi de pe site** (o versiune viitoare a site-ului adaugă `xyz`): Kotlin trebuie să le scrie înapoi neschimbate. Test în Task 2: `roundTripKeepsUnknownFields`.
2. **Stare cu tipuri greșite sau lipsă** (`nt` e text, `ui` lipsește, `warn` e număr fără `nt`): `migrate` dă același rezultat ca `mig()` de pe site. Test în Task 2: `migrateMatchesWebOracle` (fișierul-oracol conține aceste cazuri).
3. **Coduri de familie scrise altfel** (`abcde-12345`, spații, diacritice): aceeași cheie ca pe site. Test în Task 3: `normalizedCodeMatchesWeb`.
4. **Text criptat stricat sau cod greșit**: decriptarea întoarce `null`, fără excepție. Test în Task 3: `wrongCodeOrCorruptDataReturnsNull`.
5. **Rotirea ecranului sau oprirea procesului**: fila aleasă rămâne aleasă. Test în Task 4: `selectedTabSurvivesRecreation`.

---

### Task 1: Scheletul Gradle și compilarea în GitHub Actions

**Files:**
- Create: `android/settings.gradle.kts`, `android/build.gradle.kts`, `android/gradle.properties`, `android/gradle/libs.versions.toml`
- Create: `android/core/build.gradle.kts`, `android/core/src/test/kotlin/ro/latimp/core/SmokeTest.kt`
- Create: `android/app/build.gradle.kts`, `android/app/src/main/AndroidManifest.xml`, `android/app/src/main/kotlin/ro/latimp/app/MainActivity.kt`, `android/app/src/main/res/xml/lt_data_rules.xml`
- Create: `.github/workflows/android-native.yml`

**Interfaces:**
- Produces: modulele `:core` (plugin `org.jetbrains.kotlin.jvm` + `org.jetbrains.kotlin.plugin.serialization`, JVM 17) și `:app` (`com.android.application`, `org.jetbrains.kotlin.android`, `org.jetbrains.kotlin.plugin.compose`, depinde de `:core`); workflow-ul rulează `gradle :core:test :app:testDebugUnitTest :app:assembleDebug` în `android/` și încarcă APK-ul ca artefact `latimp-native-debug`.

- [ ] **Step 1: Testul de fum**

```kotlin
class SmokeTest { @Test fun buildRuns() = assertEquals(2, 1 + 1) }
```

- [ ] **Step 2: Workflow-ul `android-native.yml`**

Declanșare: `push` pe orice ramură cu `paths: ["android/**", ".github/workflows/android-native.yml"]` și `workflow_dispatch`. Pași: `actions/checkout`, `actions/setup-java` (temurin 21), `android-actions/setup-android`, `gradle/actions/setup-gradle` cu `gradle-version: "8.13"`, `cp mobile/debug.keystore ~/.android/debug.keystore`, apoi `gradle -p android :core:test :app:testDebugUnitTest :app:assembleDebug -Pvc=$((10000 + ${{ github.run_number }}))`, apoi `actions/upload-artifact` cu `android/app/build/outputs/apk/debug/*.apk`. Acțiunile fixate pe SHA, ca în `android.yml`.

- [ ] **Step 3: Fișierele Gradle și `MainActivity` minimă** (`setContent { Text("LaTimp") }`), manifestul cu valorile din Global Constraints, `versionCode = (findProperty("vc") as String?)?.toInt() ?: 1`.

- [ ] **Step 4: Push pe ramura `kotlin` și verificare**

Run: `git push -u origin kotlin && gh run watch $(gh run list -w android-native.yml -b kotlin -L1 --json databaseId -q '.[0].databaseId') --exit-status`
Expected: rulare verde, artefactul `latimp-native-debug` există.

- [ ] **Step 5: Commit** — `git commit -m "Kotlin: scheletul android/ și compilarea în Actions"` (făcut înainte de push la Step 4).

---

### Task 2: Starea în formatul site-ului (`:core`)

**Files:**
- Create: `android/tools/web-fixtures.mjs`
- Create: `android/core/src/test/resources/web/fresh.json`, `android/core/src/test/resources/web/mig-cases.json` (generate, nu scrise de mână)
- Create: `android/core/src/main/kotlin/ro/latimp/core/State.kt`
- Test: `android/core/src/test/kotlin/ro/latimp/core/StateTest.kt`

**Interfaces:**
- Produces:
  - `object LtState { const val KEY = "buzunar.v2"; fun fresh(): JsonObject; fun migrate(o: JsonObject): JsonObject; fun parse(s: String): JsonObject; fun encode(o: JsonObject): String }`
  - `parse` întoarce `fresh()` pentru text gol sau JSON invalid (ca `JSON.parse(... || "{}")` din site, fără excepție). `encode` scrie JSON compact.

- [ ] **Step 1: Scriptul-oracol `web-fixtures.mjs`**

Citește `src/parts/q2.html`, scoate cu expresie regulată linia `const fresh=...;` și funcția `function mig(o){...}`, le evaluează cu `new Function`, apoi scrie:
- `fresh.json` = `fresh()`;
- `mig-cases.json` = listă de `{in, out}` cu `out = mig(in)` pentru intrările: `{}`, `{"warn":14}`, `{"nt":"x","ui":null}`, `{"nt":{"d":3},"ui":{"fs":"l"},"items":[{"id":"a","g":"sub","t":"sub","n":"Netflix"}]}`, `{"xyz":{"k":[1,2]},"lang":"en"}`.

Run: `node android/tools/web-fixtures.mjs`
Expected: cele două fișiere apar în `android/core/src/test/resources/web/`.

- [ ] **Step 2: Testele care pică**

```kotlin
private fun res(n: String) = javaClass.getResource("/web/$n")!!.readText()
@Test fun freshMatchesWeb() = assertEquals(Json.parseToJsonElement(res("fresh.json")), LtState.fresh())
@Test fun migrateMatchesWebOracle() { Json.parseToJsonElement(res("mig-cases.json")).jsonArray.forEach {
  assertEquals(it.jsonObject["out"], LtState.migrate(it.jsonObject["in"]!!.jsonObject)) } }
@Test fun roundTripKeepsUnknownFields() { val s = """{"xyz":{"k":[1,2]},"items":[{"id":"a","zz":true}]}"""
  assertEquals(Json.parseToJsonElement(s), Json.parseToJsonElement(LtState.encode(LtState.parse(s)))) }
@Test fun invalidJsonGivesFresh() { assertEquals(LtState.fresh(), LtState.parse("")); assertEquals(LtState.fresh(), LtState.parse("{nu")) }
```

- [ ] **Step 3: Run — pică** (push; Expected: `StateTest` FAIL, `LtState` nedefinit)

- [ ] **Step 4: `State.kt`**

`fresh()` construiește exact obiectul din `fresh.json` (același set de chei și valori). `migrate(o)` = `fresh()` peste care se pun toate cheile din `o`, apoi `nt` = `fresh().nt` plus cheile lui `o.nt` dacă e obiect (altfel doar implicitele, iar dacă `o.nt` lipsește și `o.warn` e număr nenul, `nt.d = warn`), `ui` la fel cu `fresh().ui`. `parse` doar citește (`fresh()` la eroare); `migrate` rămâne separat, ca pe site.

- [ ] **Step 5: Run — trece** (Expected: `StateTest` 4/4 PASS)

- [ ] **Step 6: Commit** — `git commit -m "Kotlin core: starea în formatul site-ului, cu oracol generat din q2"`

---

### Task 3: Criptarea Familiei identică cu site-ul (`:core`)

**Files:**
- Modify: `android/tools/web-fixtures.mjs` (adaugă `family.json`)
- Create: `android/core/src/test/resources/web/family.json` (generat)
- Create: `android/core/src/main/kotlin/ro/latimp/core/FamilyCrypto.kt`
- Test: `android/core/src/test/kotlin/ro/latimp/core/FamilyCryptoTest.kt`

**Interfaces:**
- Produces:
  - `object FamilyCrypto { fun normCode(c: String): String; class Keys(val key: ByteArray, val h: String); fun derive(code: String): Keys; fun encrypt(k: Keys, json: String, iv: ByteArray = random12()): String; fun decrypt(k: Keys, b64: String): String? }`
  - `derive` primește codul deja normalizat (ca pe site). `decrypt` întoarce `null` la cod greșit, Base64 invalid sau date prea scurte.

- [ ] **Step 1: Oracolul**

`web-fixtures.mjs` folosește `globalThis.crypto.subtle` din Node exact cu parametrii din Global Constraints și scrie `family.json`: `{code:"ABCDE12345", raw:"abcde-12345 ", h:<hex>, iv:<b64 12 octeți ficși 0..11>, plain:"{\"t\":\"ITP Dacia\",\"n\":\"ă î ș ț\"}", ct:<b64 iv+criptat>}`; `normCode` se ia din `src/parts/q4b.html` (linia `const normCode=...`).

- [ ] **Step 2: Testele care pică**

```kotlin
@Test fun normalizedCodeMatchesWeb() = assertEquals(fx.code, FamilyCrypto.normCode(fx.raw))
@Test fun hashMatchesWeb() = assertEquals(fx.h, FamilyCrypto.derive(fx.code).h)
@Test fun decryptsWebCiphertext() = assertEquals(fx.plain, FamilyCrypto.decrypt(FamilyCrypto.derive(fx.code), fx.ct))
@Test fun encryptsByteIdenticalToWeb() = assertEquals(fx.ct, FamilyCrypto.encrypt(FamilyCrypto.derive(fx.code), fx.plain, Base64.getDecoder().decode(fx.iv)))
@Test fun wrongCodeOrCorruptDataReturnsNull() { val k = FamilyCrypto.derive("ZZZZZ99999")
  assertNull(FamilyCrypto.decrypt(k, fx.ct)); assertNull(FamilyCrypto.decrypt(FamilyCrypto.derive(fx.code), "AAAA")); assertNull(FamilyCrypto.decrypt(k, "%%%")) }
```

- [ ] **Step 3: Run — pică**

- [ ] **Step 4: `FamilyCrypto.kt`**

PBKDF2 scris cu `javax.crypto.Mac("HmacSHA256")` (`SecretKeyFactory` nu are `PBKDF2WithHmacSHA256` sub API 26, iar `minSdk` e 24): o singură funcție `pbkdf2(pass: ByteArray, salt: ByteArray, iter: Int): ByteArray` pentru un bloc de 32 de octeți (RFC 8018, blocul 1). AES prin `Cipher("AES/GCM/NoPadding")` cu tag de 128 biți. Base64 prin `kotlin.io.encoding.Base64.Default` (Kotlin pur, merge pe API 24; `java.util.Base64` apare abia la API 26), cu `@OptIn(ExperimentalEncodingApi::class)` dacă versiunea Kotlin o cere.

- [ ] **Step 5: Run — trece** (Expected: `FamilyCryptoTest` 5/5 PASS; testul de amprentă confirmă și PBKDF2)

- [ ] **Step 6: Commit** — `git commit -m "Kotlin core: criptarea Familiei, verificată încrucișat cu site-ul"`

---

### Task 4: Tema LaTimp și cele trei file (`:app`)

**Files:**
- Create: `android/app/src/main/kotlin/ro/latimp/app/ui/Theme.kt`
- Create: `android/app/src/main/kotlin/ro/latimp/app/ui/Shell.kt`
- Create: `android/app/src/main/res/values/strings.xml`, `android/app/src/main/res/values-en/strings.xml`
- Modify: `android/app/src/main/kotlin/ro/latimp/app/MainActivity.kt`
- Test: `android/app/src/test/kotlin/ro/latimp/app/ShellTest.kt` (Robolectric, `@Config(sdk = [35])`)

**Interfaces:**
- Consumes: nimic din `:core` încă.
- Produces: `enum class Tab { AGENDA, FREE, MORE }`; `@Composable fun LtTheme(content: @Composable () -> Unit)` (zi/noapte după sistem, culorile din Global Constraints, `FontWeight` 800/700/400 în `Typography`); `@Composable fun Shell(onExit: () -> Unit)` cu bara de jos și conținut gol pe filă (titlul filei), `rememberSaveable` pentru fila curentă, `BackHandler`: din FREE/MORE întoarce la AGENDA, din AGENDA cheamă `onExit`. Etichetele barei au `testTag("tab_agenda")`, `"tab_free"`, `"tab_more"`.

- [ ] **Step 1: Testele care pică**

```kotlin
@get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
@Test fun tabsSwitchAndBackReturnsToAgenda() { var exited = false
  rule.setContent { LtTheme { Shell { exited = true } } }
  rule.onNodeWithTag("tab_free").performClick(); rule.onNodeWithText("Timp liber", useUnmergedTree = true).assertExists()
  rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
  rule.onNodeWithTag("tab_agenda").assertIsSelected(); assertFalse(exited)
  rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; assertTrue(exited) }
@Test fun selectedTabSurvivesRecreation() { val t = StateRestorationTester(rule)
  t.setContent { LtTheme { Shell {} } }; rule.onNodeWithTag("tab_more").performClick()
  t.emulateSavedInstanceStateRestore(); rule.onNodeWithTag("tab_more").assertIsSelected() }
```

- [ ] **Step 2: Run — pică**

- [ ] **Step 3: `Theme.kt`, `Shell.kt`, șirurile ro/en, `MainActivity` cheamă `enableEdgeToEdge()` și `setContent { LtTheme { Shell(onExit = ::finish) } }`**

- [ ] **Step 4: Run — trece** (Expected: `ShellTest` 2/2 PASS, `assembleDebug` verde)

- [ ] **Step 5: Captură pe emulator pentru utilizator**

Pas nou în workflow, doar la `workflow_dispatch` cu intrarea `shots: true`: `reactivecircus/android-emulator-runner` (API 35), instalează APK-ul, `adb shell am start -n ro.latimp.app/.MainActivity`, `adb exec-out screencap -p > zi.png`, apoi `adb shell cmd uimode night yes` și `noapte.png`; ambele ca artefact `capturi`.
Run: `gh workflow run android-native.yml --ref kotlin -f shots=true` și descărcarea artefactului.
Expected: două capturi, fără bară de titlu, cu bara de jos și cele trei file, una deschisă, una închisă.

- [ ] **Step 6: Commit** — `git commit -m "Kotlin app: tema LaTimp și cele trei file, cu Înapoi nativ"`

---

## După etapa 1

- Se corectează `minSdk` în spec (23 → 24).
- Se scrie planul etapei 2 (Agenda în citire, adăugare/editare, stocarea locală, preluarea datelor), pornind de la lista exactă de ecrane din `src/parts/q3*.html`, `q8a`, `q8j`, `q9v`, `q9y` și testele t-urile lor.
- Ramura `kotlin` nu se unește în `main` până la etapa 8; `main` primește doar reparații pentru aplicația Capacitor.
