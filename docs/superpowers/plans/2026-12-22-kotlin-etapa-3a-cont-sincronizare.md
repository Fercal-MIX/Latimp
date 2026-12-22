# LaTimp Kotlin, etapa 3a: cont și sincronizare — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** aplicația Kotlin se conectează la contul LaTimp (cod pe e-mail), sincronizează agenda cu site-ul în ambele sensuri și păstrează sesiunea celor care vin din aplicația veche.

**Architecture:**
- Regulile de unire (`merge3`, ce pleacă pe server, ce contează ca schimbare) stau în `:core`, în `Sync.kt`, cu oracol din JavaScript-ul site-ului.
- `Supa` (în `:app`, `cloud/`) e un client mic peste `HttpURLConnection` pentru cele câteva adrese folosite: Auth (`otp`, `verify`, `token`, `logout`), PostgREST și Edge Functions.
- `CloudSync` leagă `AppState` de server. Starea se schimbă doar pe firul principal; rețeaua și discul sesiunii stau pe `Dispatchers.IO`.
- Sesiunea stă criptată cu o cheie din Android Keystore.

**Tech Stack:** cel din 2d. **Fără biblioteci noi.** Abatere de la spec, care numea `supabase-kt`: ar aduce Ktor și alte câteva biblioteci pentru vreo zece adrese HTTP; fără timp real și fără parole, un client mic e mai ușor de verificat.

**Spec:** `docs/superpowers/specs/2026-12-16-kotlin-native-android-design.md`, etapa 3 și „Constrângeri”. Predecesor: `docs/superpowers/plans/2026-12-19-kotlin-etapa-2d-banii.md` (gata, `4b2f571`). Urmează 3b (memento-uri locale și FCM) și 3c (widget, PIN, „Partajează”).

## Global Constraints

- **Rămân în vigoare toate constrângerile din etapele 1–2d** (`minSdk` 24 / `targetSdk` 36, versiuni fixe, compilare doar în GitHub Actions pe ramura `kotlin`, texte ro din `src/parts` și en din `i18n-en.js` copiate exact, ținte ≥ 48 dp, `today` ca parametru în `:core`, `AppState` singurul drum de scriere, nicio scriere cât timp preluarea e în curs, câmpurile necunoscute păstrate, interfața nu numește Claude).
- **Aplicația Kotlin reproduce site-ul publicat** (`src/parts/*.html`, ordinea din `src/build.sh`, ultima definiție câștigă). Pentru 3a: `q7s` (cont și sincronizare), `q5a` (rândurile din Mai mult), `q7a:122-123` (accesul se recitește), `q8g:45` (fără cereri duble), `q9i:169` (`busyNote`).
- **Codul familiei (`fam`) nu pleacă niciodată pe server**, sub nicio formă (`SBPRIV`).
- **Fără secrete în depozit.** În aplicație intră doar cheia publicabilă din `src/build_web.sh:36`. Tokenurile nu apar în jurnal, în mesaje de eroare sau în excepții.
- **Nu se scrie nimic în Supabase în producție din teste sau din CI.** Proba pe emulator folosește un server fals pe mașina din CI.
- Trafic necriptat interzis în aplicația normală; permis doar în compilarea cu `-PsbUrl=http://10.0.2.2:…`.
- **CAPTCHA:** cererea de cod pleacă fără token, ca pe site când verificarea nu merge. Comentariu `shortcut:` că, înainte ca CAPTCHA să fie pornit în Supabase, aplicația are nevoie de widget (după lansarea Kotlin, ramura `captcha-diag`).
- **Abateri hotărâte:**
  1. Foaia „Verifică e-mailul” cere codul întâi, pentru că linkul din e-mail deschide browserul și conectează site-ul, nu aplicația.
  2. Când sesiunea nu mai e valabilă dar `acct` există, rândul „Copie de siguranță” spune „Conectarea a expirat. Conectează-te din nou.” și „Gestionează” deschide foaia cu adresa de e-mail completată. Site-ul rămâne la „Se conectează la cont…”.

## Review Focus

1. **Schimbări făcute cât timp cererea e pe drum:** o editare între trimiterea lui `pull` și răspuns nu se pierde. Test în Task 3: `editDuringPullIsKept`.
2. **Două telefoane:** serverul are altă versiune (`rev`) decât baza locală; termenele adăugate în ambele părți rămân, cele șterse într-o parte și neatinse în cealaltă dispar. Teste în Task 1 (oracol) și Task 3: `conflictMergesAndPushesOnce`.
3. **Sesiune preluată din aplicația veche**, cu token expirat: se reîmprospătează o singură dată chiar dacă pornesc mai multe cereri; refuzul serverului nu șterge agenda. Teste în Task 2: `concurrentRequestsRefreshOnce`, `rejectedRefreshEndsSessionOnly`; o eroare de rețea nu încheie sesiunea: `networkErrorKeepsSession`.
4. **Prima conectare cu agendă în ambele părți:** foaia de alegere nu poate fi închisă fără alegere într-un mod care pierde ceva; până la alegere nu se trimite nimic. Test în Task 4: `nothingIsPushedBeforeChoice`.
5. **Agendă peste 2 MB sau server care refuză (429, 413, 5xx):** agenda rămâne pe telefon, reîncercare la 1, 2, 4, apoi 5 minute, fără buclă rapidă. Test în Task 3: `failedPushBacksOff`.

---

### Task 1: Regulile de sincronizare în `:core`, cu oracol

**Files:**
- Modify: `android/tools/web-fixtures.mjs` (scrie `sync-cases.json`)
- Create: `android/core/src/main/kotlin/ro/latimp/core/Sync.kt`
- Test: `android/core/src/test/kotlin/ro/latimp/core/SyncTest.kt`

**Interfaces — Produces:** `object Sync` în `ro.latimp.core`:
- `fun up(state: JsonObject): JsonObject` — `sbUp` (fără `fam`);
- `fun same(a: JsonObject?, b: JsonObject?): Boolean` — egalitatea lui `sbCmp` (fără `at`, `nl`, `acct`, `fam`);
- `fun merge(base: JsonObject?, local: JsonObject, remote: JsonObject): JsonObject` — `merge3`;
- `fun realCount(state: JsonObject?): Int` — `realN`;
- `data class Base(val rev: Long, val s: JsonObject?)`;
- `data class Pulled(val state: JsonObject, val base: Base, val push: Boolean)`; `fun pulled(local: JsonObject, base: Base, rev: Long, remote: JsonObject, now: Long): Pulled?` — ramura din `sbPull` pentru un rând existent: `null` când `rev == base.rev`; altfel starea nouă (`migrate`, `acct` și `fam` locale păstrate, `at = now` doar dacă telefonul avea schimbări), baza nouă și dacă urmează trimitere.

Compararea se face pe valori `JsonElement`, deci ordinea cheilor nu contează (serverul păstrează `jsonb` și le reordonează). E mai strict corect decât `JSON.stringify` din site; oracolul compară rezultatele ca valori.

- [ ] **Step 1: Oracolul.** Evaluează `merge3`, `sbUp`, `sbCmp`, `realN` și partea de date din `sbPull` pe: fără bază; termen adăugat aici / dincolo / în ambele; editat aici, șters dincolo și invers; același termen editat în ambele; mașini; listă fără `id` (`tl` cu text); cheie necunoscută doar pe server; `fam` și `acct` diferite; `nt`/`ui` incomplete.
- [ ] **Step 2: Testele care pică:** `mergeMatchesWebOracle`, `pulledMatchesWebOracle`, `familyCodeNeverGoesUp`, `keyOrderIsNotAChange`, `exampleItemsDoNotCount`.
- [ ] **Step 3: Run — pică · Step 4: Implementare · Step 5: Run — trece** (generatorul fără deviere)
- [ ] **Step 6: Commit:** `git commit -m "Kotlin core: regulile de sincronizare cu contul, cu oracol"`

---

### Task 2: Clientul Supabase și sesiunea păstrată criptat

**Files:**
- Create: `android/app/src/main/kotlin/ro/latimp/app/cloud/Supa.kt`, `cloud/SessionStore.kt`
- Modify: `data/LegacyImport.kt`, `AndroidManifest.xml` (`INTERNET`, `ACCESS_NETWORK_STATE`), `app/build.gradle.kts` (`SB_URL` și `SB_KEY` în `BuildConfig`, `-PsbUrl`, trafic necriptat doar atunci)
- Test: `app/src/test/kotlin/ro/latimp/app/cloud/SupaTest.kt`, `SessionStoreTest.kt`, `LegacyImport` testele existente

**Interfaces:**
- Produces:
  - `data class Session(val access: String, val refresh: String, val exp: Long, val userId: String, val email: String)` cu `toString()` fără tokenuri;
  - `class SessionStore(file: File, key: () -> SecretKey) { fun load(): Session?; fun save(s: Session?) }` — AES-GCM, IV nou la fiecare scriere, scriere atomică; un fișier care nu se decriptează se șterge și dă `null`; `fun keystoreKey(): SecretKey` pentru aplicația reală;
  - `class SupaError(val status: Int, val code: String?) : IOException` (status 0 = fără rețea);
  - `class Supa(url: String, key: String, store: SessionStore, now: () -> Long)` cu `val session: StateFlow<Session?>` și funcțiile `suspend`: `sendCode(email)`, `verify(email, code): Session`, `signOut(localOnly: Boolean)`, `rest(method, path, body: JsonElement?, prefer: String?): JsonElement`, `rpc(name, body): JsonElement`, `function(name, body): JsonElement`.
- Consumes: cheia `latimp.auth` din preluare (`access_token`, `refresh_token`, `expires_at`, `user.id`, `user.email`).

Reguli:
- `sendCode`: `POST /auth/v1/otp` cu `create_user: true`; `verify`: `POST /auth/v1/verify` cu `type: "email"`; reîmprospătare: `POST /auth/v1/token?grant_type=refresh_token`.
- Tokenul se reîmprospătează cu 60 s înainte de expirare și o dată la un 401, sub un `Mutex`; 400/401/403 la reîmprospătare încheie sesiunea (`session = null`), orice altă eroare o păstrează.
- Timp de așteptare 15 s la conectare și 30 s la citire; tot ce atinge rețeaua rulează pe `Dispatchers.IO`.
- `LegacyImport`: mută `latimp.auth` în `SessionStore` și o scoate din `legacy-localstorage.json`, inclusiv la cei care au preluat deja datele cu o versiune mai veche. Dacă salvarea criptată nu reușește, copia rămâne și se reîncearcă la pornirea următoare.

- [ ] **Step 1: Testele care pică** (server local `com.sun.net.httpserver` în test):
  - `sendCodeAndVerifyMatchSupabaseContract` (căi, antete `apikey` și `Authorization`, corpuri);
  - `concurrentRequestsRefreshOnce`, `rejectedRefreshEndsSessionOnly`, `networkErrorKeepsSession`;
  - `errorsNeverContainTokens`;
  - `sessionRoundTripsEncrypted` (fișierul nu conține tokenul în clar), `unreadableSessionIsDropped`;
  - `legacySessionMovesAndLeavesNoCopy`, `failedSessionSaveKeepsLegacyCopy`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: clientul Supabase și sesiunea criptată cu cheie din Keystore"`

---

### Task 3: Sincronizarea agendei și copiile din panou

**Files:**
- Create: `cloud/CloudSync.kt`, `cloud/ConfigCache.kt`
- Modify: `data/AppState.kt`, `MainViewModel.kt`, `MainActivity.kt`
- Test: `cloud/CloudSyncTest.kt`, `cloud/ConfigCacheTest.kt`, testele `AppState`

**Interfaces:**
- Consumes: `Sync.*`, `Supa.rest`.
- Produces:
  - `AppState.adopt(s: JsonObject)` — ca `store()` din site: pune starea și o scrie fără să schimbe `at`; `AppState.onSaved: (() -> Unit)?` chemat după fiecare `commit`/`update` reușit în memorie;
  - `enum class SyncStatus { None, Connecting, Checking, Saved, Failed, Expired }`; `data class SyncInfo(val status: SyncStatus, val at: Long)`;
  - `class CloudSync(app: AppState, supa: Supa, baseFile: File, scope: CoroutineScope, now: () -> Long)` cu `val info: StateFlow<SyncInfo>`, `val events: SharedFlow<Event>` (`Saving`, `Saved`, `Busy`), `fun kick()` (pornire, revenire în prim-plan, rețea revenită), `suspend fun remote(): Pair<Long, JsonObject>?`, `fun keepBase(b: Sync.Base)`, `fun clear()`;
  - `class ConfigCache(dir: File, supa: Supa)` cu `fx` și `rules` ca `StateFlow<JsonObject?>`: pornește din copia preluată, apoi citește `app_config` (`key in (app, content, fx)`) la pornire și după 5 minute în fundal; o citire eșuată păstrează copia.

Reguli, ca în `sbPull`/`sbPush`: trimitere la 1,2 s după ultima salvare; `PATCH user_state?user_id=eq.…&rev=eq.…` cu `Prefer: return=representation` și `select=rev`, sau `POST` când nu există rând; zero rânduri sau `23505` la inserare → citire și unire; `device` ≤ 80 de caractere; reîncercare la 1, 2, 4, apoi 5 minute; la 429 sau `PT429` mesajul „Sunt multe cereri acum. Salvăm automat peste un minut.”, cel mult o dată pe minut. Unirea se calculează pe firul principal, pe starea din momentul răspunsului. Insula arată „Se salvează…” doar dacă trimiterea ține peste 700 ms, apoi „Salvat”.

- [ ] **Step 1: Testele care pică:** `firstPushInserts`, `pushUsesRevAndKeepsBase`, `conflictMergesAndPushesOnce`, `editDuringPullIsKept`, `failedPushBacksOff`, `busyIsAnnouncedOncePerMinute`, `familyCodeStaysLocal`, `nothingSyncsWhileImportPending`, `pullDoesNotTouchAt` (fără schimbări locale), `configFailureKeepsCache`.
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: agenda se sincronizează cu contul; cursul și regulile vin de pe server"`

---

### Task 4: Contul în Mai mult

**Files:**
- Create: `android/app/src/main/kotlin/ro/latimp/app/account/AccountBlock.kt`, `account/AccountSheet.kt`, `account/AccountFlow.kt`, `android/docs/ref/3a/` (capturi de pe site)
- Modify: `ui/Shell.kt`, șirurile ro și en
- Test: `app/src/test/kotlin/ro/latimp/app/account/AccountTest.kt`

**Interfaces:** Consumes: `Supa`, `CloudSync`, `Sync.realCount`. Produces: `class AccountFlow(app, supa, sync)` cu starea foii (`Start`, `Code`, `Me`, `Choose`) și acțiunile; `@Composable fun AccountBlock(...)`, `@Composable fun AccountSheet(...)`.

- Blocul „Cont și copie de siguranță” sub „Banii mei”: „Creează un cont sau conectează-te” sau „Cont · adresa” cu „Gestionează”, și „Copie de siguranță” cu textele de stare din `q5a:13`. Celelalte rânduri ale grupului vin la etapele 6 și 7 (`shortcut:`).
- Foaia, cu textele din `q7s:77-85` și abaterile 1 și 2: adresa, bifa de 16 ani (`age16` se scrie la prima cerere), legăturile legale, „Trimite e-mailul” cu pauza de 60 s, codul (6–10 cifre), „Trimite alt e-mail”, „Altă adresă”, mesajele de eroare, contul cu deconectare și ștergere în două atingeri.
- Conectarea (`sbJoin`, `sbPick`, `sbDone`): dacă și contul, și telefonul au termene, foaia „Ai deja o agendă în cont”; fără alegere, conectarea se anulează (sesiunea se încheie local) și nimic nu se schimbă. Mesajele finale apar în insulă.
- Deconectarea păstrează agenda pe telefon. Ștergerea cheamă `delete-account`, cu mesajele pentru abonament activ, apoi curăță local ca `q7s:150`.
- O a doua atingere cât timp cererea e în lucru nu trimite altă cerere.

- [ ] **Step 1: Capturile de pe site** în `android/docs/ref/3a/` (scriptul `ref3a.py`, după `ref2d.py`): blocul fără cont și cu cont, foaia cu adresa, foaia cu codul, contul, alegerea.
- [ ] **Step 2: Testele care pică:** `ageConfirmationIsRequiredOnce`, `badEmailIsRejected`, `resendWaitsSixtySeconds`, `codeSignsInAndAdoptsCloudAgenda`, `bothAgendasAskToChoose`, `nothingIsPushedBeforeChoice`, `closingChoiceCancelsSignIn`, `signOutKeepsAgenda`, `deleteNeedsTwoTapsAndExplainsActiveSubscription`, `expiredSessionOffersSignInAgain`, `doubleTapSendsOnce`.
- [ ] **Step 3: Run — pică · Step 4: Implementare · Step 5: Run — trece**
- [ ] **Step 6: Commit:** `git commit -m "Kotlin app: contul în Mai mult (cod pe e-mail, alegerea agendei, deconectare, ștergere)"`

---

### Task 5: Proba pe emulator

**Files:** Create: `android/tools/fake-supabase.mjs` (Node, fără dependențe). Modify: `.github/android-shots.sh`, `.github/workflows/android-native.yml`, `android/tools/seed-webview.mjs`.

Serverul fals ține un rând `user_state` cu `rev`, acceptă codul `12345678`, reîmprospătează tokenul o singură dată per `refresh_token` (rotație, ca Supabase) și scrie cererile într-un jurnal. După pașii din 2d (rămân verzi, la fel ca poarta logcat):
1. **Preluarea:** datele de test au `latimp.auth` cu token expirat; după actualizare aplicația e conectată, `legacy-localstorage.json` nu mai conține `refresh_token`, iar jurnalul arată o singură reîmprospătare.
2. **Trimitere:** adaugă un termen; rândul de pe server îl conține și nu conține `fam`.
3. **Aducere și unire:** serverul fals primește un termen „din alt telefon”; aplicația revine în prim-plan; ambele termene sunt pe ecran, pe disc și pe server.
4. **Fără rețea:** serverul răspunde 503; un termen adăugat rămâne pe disc; după revenire ajunge pe server.
5. **Deconectare și conectare** cu codul, apoi „Ai deja o agendă în cont” → „Folosește agenda din cont”.

Capturi: `account-block.png`, `account-start.png`, `account-code.png`, `account-choose.png`, `account-me.png`, comparate cu `android/docs/ref/3a/`.

- [ ] **Step 1: Pașii și rularea · Step 2: Jobul e verde, capturile comparate, diferențele în raport**
- [ ] **Step 3: Commit:** `git commit -m "Kotlin CI: proba contului și a sincronizării pe emulator"`

---

## După 3a
- Capturile se trimit utilizatorului, cu cele două abateri și înlocuirea `supabase-kt`.
- 3b: memento-uri locale, FCM (`register_fcm`, `set_reminders`), ecranul Notificări. 3c: widgetul, PIN-ul, „Partajează → LaTimp”.
- **De ținut minte:** CAPTCHA nu se pornește în Supabase cât timp există utilizatori pe varianta Kotlin fără widget.
