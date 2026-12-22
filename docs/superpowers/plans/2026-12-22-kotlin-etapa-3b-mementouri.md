# LaTimp Kotlin, etapa 3b: memento-uri și notificări — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** aplicația Kotlin amintește de termene ca aplicația de acum: notificări programate pe telefon, care merg fără internet și cu aplicația închisă, sau notificări de la server (FCM) pentru cine are cont, plus ecranul Notificări.

**Architecture:**
- Programul memento-urilor (`remPlan` cu toate învelitorile lui) e o funcție pură în `:core`, cu oracol din site.
- Obiectele care țin starea trec din `ViewModel` într-un singur loc pe proces (`LatimpApp`), pentru că alarmele și FCM rulează fără ecran.
- Pe telefon se pune o singură alarmă, pentru cel mai apropiat memento; când sună, arată ce a ajuns la termen și o pune pe următoarea.
- FCM: aplicația trimite programul la server (`set_reminders`) și înregistrează telefonul (`register_fcm`); serverul de acum rămâne neschimbat.

**Tech Stack:** cel din 3a, plus `com.google.firebase:firebase-messaging` la versiune fixă (singura bibliotecă nouă; fără Analytics) și pluginul `com.google.gms.google-services`, cu `mobile/google-services.json` din depozit.

**Spec:** `docs/superpowers/specs/2026-12-16-kotlin-native-android-design.md`, „Funcții de adus la paritate”, punctul 5. Predecesor: `docs/superpowers/plans/2026-12-22-kotlin-etapa-3a-cont-sincronizare.md`. Urmează 3c (widget, PIN, „Partajează”).

## Global Constraints

- **Rămân în vigoare toate constrângerile din etapele 1–3a** (`AppState` singurul drum de scriere, pe firul principal; nicio scriere și nicio programare cât timp preluarea e în curs; `fam` nu pleacă de pe telefon; fără tokenuri în jurnal, inclusiv tokenul FCM; texte ro din `src/parts`, en din `i18n-en.js`; ținte ≥ 48 dp; `today`/`now` ca parametri în `:core`; temă de zi și de noapte lizibile; nimic scris în producție din teste sau CI).
- **Site-ul publicat e modelul.** Pentru 3b: `remDays`, `remAt`, `notifView` (`q5c`), `pushBanner`, `pauseOn` și istoricul (`q5f`), `remPlan` (`q7p`) învelit în `q7x`, `q8b`, `q8c`, `q9w`, partea nativă (`q9n`), e-mailul (`q7y`). Ultima definiție câștigă.
- **Niciodată două notificări pentru același memento:** cu FCM activ pe telefon, alarma locală nu e pusă; fără cont, fără token sau cu `flags.fcm` oprit, memento-urile sunt locale.
- **Programul se reface din `app.state`**, nu din `onSaved`: și termenele venite din cont (`adopt`) primesc memento.
- **Fără permisiunea de alarme exacte.** Se folosește `setAndAllowWhileIdle`, ca aplicația de acum. Notificarea poate întârzia câteva minute când telefonul doarme.
- Funcțiile Control din Notificări (`reminders_extra`, `weekly_summary`, `custom_reminder`) sunt deschise acum tuturor de lansarea gratuită; comentariu `shortcut:` că `can()` vine la etapa 6.
- Rezumatul săptămânal ca notificare intră aici; cardul „Săptămâna ta” din Agendă vine la etapa 4 (`shortcut:`).

## Review Focus

1. **Trecerea de la aplicația veche:** cine avea notificările pornite (`latimp.ln`, `S.nt.push`) le are în continuare, fără să apese ceva; tokenul FCM vechi nu lasă notificări duble. Test în Task 3 și Task 5.
2. **Permisiunea refuzată sau retrasă din setările telefonului** (Android 13+): ecranul spune adevărul și duce la setările aplicației; nimic nu se blochează. Test în Task 3.
3. **Repornirea telefonului, schimbarea orei sau a fusului, actualizarea aplicației:** memento-urile rămân programate, la ora locală corectă, inclusiv peste schimbarea orei de vară. Test în Task 2 (fus Europe/Bucharest, martie și octombrie) și Task 3.
4. **Telefon oprit la ora memento-ului:** la pornire se arată ce s-a ratat în ultimele 24 de ore, o singură dată, nu tot istoricul. Test în Task 3.
5. **Termen șters, rezolvat sau amânat după programare:** nu mai sună. Test în Task 3.

---

### Task 1: Un singur loc pentru stare, pe tot procesul

**Files:** Create: `android/app/src/main/kotlin/ro/latimp/app/LatimpApp.kt`. Modify: `MainViewModel.kt`, `MainActivity.kt`, `AndroidManifest.xml`, testele care construiesc `MainViewModel`.

**Interfaces — Produces:** `class LatimpApp : Application() { val core: AppCore }`; `class AppCore(ctx: Application, scope: CoroutineScope)` cu `app: AppState`, `sync: CloudSync?`, `supa`, `config`, `suspend fun ready()` (preluarea și încărcarea, o singură dată pe proces, oricine o cere primul). `MainViewModel` păstrează doar starea ecranului.

Pornirea din fundal (alarmă, FCM) încarcă starea, dar nu pornește WebView-ul pentru preluare: dacă preluarea nu e gata, componenta din fundal nu face nimic.

- [ ] **Step 1: Testele care pică:** `twoViewModelsShareOneState`, `readyRunsImportOnce`, `backgroundStartDoesNotImport`, `rotationKeepsSyncRunning`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: starea și sincronizarea trăiesc o singură dată pe proces"`

---

### Task 2: Programul memento-urilor în `:core`, cu oracol

**Files:** Modify: `android/tools/web-fixtures.mjs` (`reminder-cases.json`). Create: `android/core/src/main/kotlin/ro/latimp/core/Reminders.kt`. Test: `core/src/test/kotlin/ro/latimp/core/RemindersTest.kt`.

**Interfaces — Produces:** `object Reminders`:
- `data class Reminder(val at: Instant, val title: String, val body: String, val tag: String)`; `fun itemId(tag: String): String?`;
- `fun plan(state: JsonObject, now: Instant, zone: ZoneId, rl: JsonObject, names: Map<String, String>): List<Reminder>` (`rl` din `Config.rl`, limba din `state.lang`) — `remPlan` final (cel mult 200, 60 de zile), cu rezumatul săptămânal, recapitularea lunară, amânările, pregătirea reînnoirii și memento-ul de test;
- `fun days(state: JsonObject, item: JsonObject?, rl: JsonObject): Pair<List<Int>, Boolean>` — `remDays` final (`q5c` învelit în `q8a:165`: „memento din timp”, `nt.smart`), cu `RCUT`; `fun at(state: JsonObject, due: LocalDate, k: Int, zone: ZoneId): Instant`;
- `fun set(nt: JsonObject, key: String, value: String): JsonObject?` — `ntSet` (normalizările; `null` = valoare refuzată); `fun paused(state: JsonObject, today: LocalDate): Boolean`; `fun pause(state: JsonObject, until: LocalDate?, today: LocalDate): JsonObject?` — `pauseSet` (`until = null` repornește; rezultat `null` = dată refuzată);
- `data class Banner(val title: String, val body: String)`; `fun banner(state: JsonObject, now: Instant, zone: ZoneId, rl: JsonObject, names: Map<String, String>): Pair<JsonObject, Banner?>` — `remCheck` învelit în `q5f` (starea nouă are `nl` și istoricul `nh`, cel mult 50).

- [ ] **Step 1: Oracolul**, rulat cu `TZ=Europe/Bucharest` și cu UTC: ore înainte și după schimbarea orei, termen adăugat prea aproape, repetări care nu încap, `mu`, `rd` pe element, `nt.smart` pornit și oprit, `nt.test`, pauză, amânări, ghiduri cu `lead`, ro și en, peste 200 de memento-uri, date stricate, `nt` lipsă.
- [ ] **Step 2: Testele care pică · Step 3: Run — pică · Step 4: Implementare · Step 5: Run — trece**
- [ ] **Step 6: Commit:** `git commit -m "Kotlin core: programul memento-urilor, cu oracol"`

---

### Task 3: Notificările locale

**Files:** Create: `android/app/src/main/kotlin/ro/latimp/app/remind/Scheduler.kt`, `remind/ReminderReceiver.kt`, `remind/Notifier.kt`, pictograma de notificare. Modify: `AndroidManifest.xml` (`POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, receptorii), `AppCore`, `MainActivity.kt` (deschide termenul).

**Interfaces — Produces:** `class Scheduler(ctx: Context, core: AppCore, now: () -> Instant)` cu `fun refresh()` (la 1,5 s după o schimbare a stării și la revenirea în aplicație), `fun fire()`; `class Notifier(ctx)` cu `fun show(r: Reminder)`, `fun state(): PushState` (`On`, `Off`, `Denied`); preferințele locale `ln` (pornit pe acest telefon), preluate din `latimp.ln`.

- Programul curent se păstrează pe disc, ca alarma să poată suna și fără să recalculeze; la sunet se verifică în starea curentă că termenul mai există și mai cere acel memento.
- Un canal „Memento-uri”. Atingerea deschide termenul în editare, ca `q9n`; termen dispărut → Agenda.
- Recalculare la `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED`.

- [ ] **Step 1: Testele care pică:** `schedulesNearestOnly`, `firesDueAndArmsNext`, `missedWithinDayShownOnce`, `deletedOrSnoozedItemDoesNotFire`, `adoptedItemsGetReminders`, `pausedSchedulesNothing`, `legacyOnFlagIsKept`, `deniedPermissionIsReported`, `rebootAndTimeChangeReschedule`, `tapOpensItem`, `nothingScheduledWhileImportPending`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: memento-uri programate pe telefon"`

---

### Task 4: Ecranul Notificări și bannerul din aplicație

**Files:** Create: `android/app/src/main/kotlin/ro/latimp/app/remind/NotifScreen.kt`, `android/docs/ref/3b/`. Modify: `ui/Shell.kt` (rândul din Mai mult, Înapoi, legătura din insulă), `edit/EditSheet.kt` (linia „Memento: …”), șirurile ro și en.

Rândul „Notificări” în Mai mult, cu `remSum`; ecranul cu toate secțiunile din `notifView` final (primul memento, repetare, „Cum arată”, „Acte importante” cu `smartTg`, alte mesaje cu recapitularea lunară, rezumatul săptămânal și „Anunțuri LaTimp”, unde le primești, pauză, ultimele notificări, notificarea de test, „Memento de test peste o oră”). După primul termen salvat, întrebarea `primeOpen` (`q8b`, previzualizarea din `q8i`), o singură dată (`nt.ask`). „Pe e-mail” apare doar când `app_config.app.mail_rem.on` e pornit. Bannerul `remCheck`, așa cum îl arată site-ul publicat (`q5c`, `q5f`, intrarea din `q8i`), cu istoricul `S.nh`.

- [ ] **Step 1: Capturile de pe site** în `android/docs/ref/3b/` (`ref3b.py`): sus, repetare pornită, pauză, istoric.
- [ ] **Step 2: Testele care pică:** `daysAndHourWriteOnce`, `invalidHourIsRefused`, `repeatShowsHowItLooks`, `pauseUntilDateAndResume`, `historyShowsAndClears`, `bannerShowsMissedOnceAndKeepsHistory`, `turningOnAsksPermission`, `deniedLinksToSystemSettings`, `emailRowFollowsServerSwitch`, `backReturnsToMore`, `testInAnHourSchedulesAndCancels`, `primeAsksOnceAfterFirstItem`.
- [ ] **Step 3: Run — pică · Step 4: Implementare · Step 5: Run — trece**
- [ ] **Step 6: Commit:** `git commit -m "Kotlin app: ecranul Notificări, pauza, istoricul și bannerul"`

---

### Task 5: Memento-uri de la server (FCM)

**Files:** Create: `android/app/src/main/kotlin/ro/latimp/app/remind/Fcm.kt` (serviciul și înregistrarea). Modify: `libs.versions.toml`, `build.gradle.kts`, `AndroidManifest.xml`, `Scheduler.kt`, `account/AccountFlow.kt`, `cloud/ConfigCache.kt` (`flags.fcm`).

**Interfaces — Produces:** `interface TokenSource { suspend fun token(): String; suspend fun delete() }` (Firebase în aplicație, fals în teste); `class PushLink(core, tokens)` cu `active: StateFlow<Boolean>`, `error: StateFlow<String?>`, `fun kick()`, `suspend fun drop()`; trimiterea programului prin `rpc("set_reminders")`, la 2 s după schimbare, doar când diferă de ultimul trimis și `nt.push` sau `nt.mail` e pornit.

- Înregistrarea cu `register_fcm`; token reînnoit → înregistrat din nou; eroarea se arată în Notificări cu „Încearcă din nou”, fără token în text.
- Tokenul se șterge de pe server la deconectare (înainte de încheierea sesiunii), la oprirea notificărilor și la ștergerea contului.
- Notificarea primită cu aplicația deschisă se afișează; atingerea deschide termenul (`data.it`).
- Trecerea local ↔ server nu lasă niciun memento nici dublu, nici pierdut: alarma locală se oprește abia după ce `register_fcm` și `set_reminders` au reușit.

- [ ] **Step 1: Testele care pică:** `planIsSentWhenItChanges`, `localAlarmsStopOnlyAfterServerIsReady`, `flagOffKeepsLocal`, `signOutRemovesTokenFirst`, `tokenRefreshRegistersAgain`, `failedRegistrationKeepsLocalAndExplains`, `pushOffWithMailKeepsServerPlan`, `tokenNeverLogged`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: memento-uri de la server prin FCM"`

---

### Task 6: Proba pe emulator

**Files:** Modify: `.github/android-shots.sh`, `android/tools/fake-supabase.mjs`, `android/tools/seed-webview.mjs`, `android-native.yml`.

După pașii din 3a (rămân verzi, ca și poarta logcat; totul în limita de 45 de minute):
1. Datele de test au `latimp.ln = "1"`; după actualizare, `dumpsys alarm` arată alarma LaTimp fără nicio apăsare.
2. Ora emulatorului trece peste memento, cu aplicația închisă: notificarea apare (`dumpsys notification`), cu titlul și textul corecte; atingerea deschide termenul.
3. Repornirea emulatorului: alarma e la loc.
4. Termenul șters: nu mai sună.
5. Cu serverul fals: `set_reminders` primește programul, `register_fcm` primește un token fals (compilarea cu `-PsbUrl` folosește sursa falsă de tokenuri, deci nu atinge Firebase), alarma locală dispare; la deconectare revine.
6. Ecranul Notificări, zi și noapte.

- [ ] **Step 1: Pașii și rularea · Step 2: Jobul e verde, capturile comparate cu `android/docs/ref/3b/`**
- [ ] **Step 3: Commit:** `git commit -m "Kotlin CI: proba memento-urilor pe emulator"`

---

## După 3b
- FCM real se încearcă pe telefonul utilizatorului, cu un APK de test (nu în CI).
- 3c: widgetul, PIN-ul, „Partajează → LaTimp”.
