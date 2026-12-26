# LaTimp Kotlin, etapa 4a: Familia — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** în aplicația Kotlin poți crea o familie sau intra într-una cu un cod, alegi ce termene distribui și vezi termenele celorlalți, amestecat cu cei care folosesc încă site-ul sau aplicația de acum.

**Architecture:**
- `FamilyCrypto` există din etapa 1 și e identică octet cu octet cu site-ul. Peste ea, `Family` în `:core`: ce pleacă, ce se acceptă la citire și rândurile de pe card, funcții pure cu oracol din site.
- `FamilySync` în `:app`, unul pe proces, lângă `CloudSync`: scrie pachetul propriu și citește pachetele grupului prin `Supa.rest`. Ce vine de la ceilalți stă doar în memorie, ca pe site; nu intră în agendă, în copie sau pe disc.
- Ecranul: o foaie (`LtSheet`), un card în „Mai mult”, căsuța din formular și eticheta „distribuit” de pe card.

**Tech Stack:** cel din 3c. Nicio bibliotecă nouă.

**Spec:** `docs/superpowers/specs/2026-12-16-kotlin-native-android-design.md`, punctul 6. Predecesor: `docs/superpowers/plans/2026-12-25-kotlin-etapa-3c-widget-pin-partajare.md`. Urmează 4b: Rezolvă (Life Radar, reînnoire, pregătire, Life Events), apoi 4c: rezumatele (săptămâna, luna, anul).

## Global Constraints

- **Rămân în vigoare toate constrângerile din etapele 1–3c** (`AppState` singurul drum de scriere; nimic scris cât timp preluarea e în curs; fără secrete în jurnal; texte ro din `src/parts`, en din `i18n-en.js`; ținte ≥ 48 dp; zi și noapte; TalkBack; foile prin `LtSheet`, meniurile cu cheia `LocalLocked`; nimic vizibil cu aplicația blocată).
- **Site-ul publicat e modelul:** `q4b.html` (derivare, card, foaie), `q7f.html:40-85` (varianta web, care o înlocuiește pe cea din `q4b` pentru rețea, deschidere și ieșire), `q5e.html:37` (cadourile distribuite), `q3c.html:57,92,127` și `q3b.html:43` (căsuța și eticheta), `q5h.html:36,40`, `q9v.html:84,96`. Ultima definiție câștigă.
- **Codul familiei e cheia de criptare.** Nu ajunge pe server, în jurnal, în starea salvată a activității, în mesaje de eroare sau în copia din cont (`Sync.up` îl scoate deja). Se salvează doar în agenda de pe telefon (`fam`), ca pe site.
- **Pleacă doar ce e bifat:** pentru fiecare termen cu `sh` și `g != "sub"`: titlul, data, `t`, `g`, `rep`, `a`. Nota, prețul și restul câmpurilor nu pleacă niciodată. Cel mult 100 de termene și 50 de cadouri.
- **Tabelul** `family_blobs`: `user_id` (cheie primară), `group_hash` (16–128 de caractere), `blob` (cel mult 400 000), `updated_at`. RLS lasă citirea grupului doar după ce propriul rând are același `group_hash`: întâi scrierea, apoi citirea. Limita serverului: 30 de scrieri pe minut. Nu se schimbă nimic pe server.
- **Ce vine de la ceilalți e text străin:** numele se taie la 30, titlurile la 60 pe card, cel mult 100 de termene de persoană; date invalide, tipuri greșite și pachete care nu se decriptează se sar, fără eroare.
- `derive` durează (120 000 de iterații, de două ori): doar în afara firului principal, o singură dată pe cod.
- Familia e funcție Control (`family`), deschisă acum tuturor; comentariu `shortcut:` că `gate` vine la etapa 6. Se ascunde dacă `flags.fam` e `false` în configurația de pe server.

## Review Focus

1. **Un termen nebifat, o notă sau un preț nu are voie să ajungă în pachet**, nici după editare, unirea cu cealaltă agendă, ieșirea din familie sau schimbarea grupului termenului în „Abonamente”. Test în Task 1.
2. **Schimbarea codului, ieșirea din familie, ieșirea din cont, alt cont pe același telefon:** cine nu mai are voie nu mai primește nimic, iar pachetul vechi dispare de pe server; un răspuns întârziat nu aduce înapoi membrii vechi. Test în Task 2.
3. **Fără internet sau cu serverul picat:** codul creat rămâne valabil, foaia spune ce se întâmplă, iar trimiterea se reia singură. Site-ul tace în acest caz. Test în Task 2 și Task 3.
4. **Doi membri, unul pe site și unul pe Kotlin,** cu diacritice, emoji și 100 de termene, se citesc unul pe altul. Test în Task 1.
5. **Codul scris greșit** (litere mici, spații, liniuță, `O` în loc de `0`, un cod care nu e al nimănui): omul află că e singur în familie, nu rămâne cu impresia că a intrat la ceilalți. Test în Task 3.

---

### Task 1: `Family` în `:core`, cu oracol din site

**Files:** Create: `android/core/src/main/kotlin/ro/latimp/core/Family.kt`. Modify: `android/tools/web-fixtures.mjs` (`family-cases.json`), filtrul de căi din `android-native.yml` (`q4b`, `q5e`, `q7f`). Test: `core/src/test/kotlin/ro/latimp/core/FamilyTest.kt`.

**Interfaces — Consumes:** `FamilyCrypto`, `Agenda` (titlu, `okDate`, `addM`). **Produces:**

```kotlin
object Family {
    data class Member(val user: String, val name: String, val items: List<JsonObject>, val gifts: List<JsonObject>)
    data class Row(val who: String, val title: String, val date: LocalDate)
    fun payload(state: JsonObject, titles: …): JsonObject?      // {w, it, gc}; null fără `fam`
    fun member(user: String, plain: String): Member?            // null dacă nu e un pachet
    fun rows(members: List<Member>, today: LocalDate): List<Row> // sortate; data care trece se mută cu `rep` la cele cu `a`
    fun newCode(random: SecureRandom): String                    // 10 caractere din `FA`
    fun format(code: String): String                             // XXXXX-XXXXX
}
```

- Titlul din pachet e cel de pe site (`ttl`), în română, oricare ar fi limba telefonului: așa îl văd și cei de pe site.
- Ordinea cheilor și tipurile din pachet sunt ca pe site (`a` e 0 sau 1, `rep` numeric).

- [ ] **Step 1: Oracolul:** stări cu termene din toate grupurile, bifate și nebifate, abonament bifat (nu pleacă), notă și preț, cadouri distribuite, peste 100 de termene, peste 50 de cadouri; pachete străine normale, cu câmpuri lipsă, cu tipuri greșite, cu date invalide, cu titluri lungi; mutarea datelor la 29 februarie și 31 ale lunii.
- [ ] **Step 2: Testele care pică:** `payloadMatchesWebOracle`, `onlyCheckedItemsLeave`, `noteAndPriceNeverLeave`, `memberMatchesWebOracle`, `rowsMatchWebOracle`, `brokenPacketsAreSkipped`, `sitePacketIsReadAndBack` (criptat cu codul site-ului în node, citit aici, și invers), `codeUsesSiteAlphabet`.
- [ ] **Step 3: Run — pică · Step 4: Implementare · Step 5: Run — trece**
- [ ] **Step 6: Commit:** `git commit -m "Kotlin core: pachetul Familiei, cu oracol din site"`

---

### Task 2: `FamilySync`

**Files:** Create: `android/app/src/main/kotlin/ro/latimp/app/family/FamilySync.kt`. Modify: `LatimpApp.kt` (unul pe proces), `account/AccountFlow.kt` (ieșirea din cont, ștergerea contului), `cloud/ConfigCache.kt` (`flags.fam`), `android/tools/fake-supabase.mjs` (`family_blobs`, cu regula de citire a grupului). Test: `app/src/test/kotlin/ro/latimp/app/family/FamilySyncTest.kt`.

**Interfaces — Consumes:** `Family` din Task 1, `Supa.rest`, `AppState.update`, `CloudSync.signedIn`. **Produces:**

```kotlin
class FamilySync(app: AppState, supa: Supa, sync: CloudSync, scope: CoroutineScope, …) {
    enum class Status { Off, NoAccount, Working, Ready, Failed }
    val members: StateFlow<List<Family.Member>>
    val status: StateFlow<Status>
    fun kick()                                  // la deschidere, la revenire, la revenirea rețelei
    fun start(code: String, who: String)        // creare și intrare
    fun rename(who: String)
    suspend fun rotate()                        // cod nou
    suspend fun leave()                         // scoate `fam` și `sh`, șterge pachetul
}
```

- Trimiterea: la 1,5 s după o schimbare a stării, doar dacă pachetul diferă de ultimul trimis; după trimitere se citește grupul. Scriere cu `on_conflict=user_id` și `Prefer: resolution=merge-duplicates`.
- Citirea: la pornire, la revenirea în aplicație și după fiecare trimitere. Rândul propriu se sare. Un răspuns pentru alt cod sau alt cont se aruncă.
- Eșecul se reia cu pauzele din `CloudSync`; limita serverului (429) nu se bate.
- `leave` și ștergerea contului: `fam` pleacă din stare chiar dacă serverul nu răspunde, iar ștergerea pachetului se reia până reușește (ținută minte pe telefon, fără cod: doar că mai e de șters). Ieșirea din cont șterge pachetul înainte de închiderea sesiunii, cel mult 5 s, ca `PushLink.drop`, și golește membrii; `fam` rămâne pentru același cont, ca azi.
- **Abatere de la site:** ieșirea din cont lasă pe site pachetul pe server, deci ceilalți îl văd în continuare; aici se șterge și se pune la loc la reconectarea cu același cont. Se spune utilizatorului.
- În fundal (alarme, FCM) familia nu pornește nimic.

- [ ] **Step 1: Testele care pică:** `writesThenReadsGroup`, `unchangedPacketIsNotSent`, `ownRowIsSkipped`, `lateAnswerOfOldCodeIsDropped`, `rotateReplacesPacket`, `leaveDeletesPacketAndUnchecks`, `leaveOfflineDeletesLater`, `signOutDeletesPacket`, `otherAccountDoesNotInheritFamily`, `deletedAccountForgetsFamily`, `offlineRetries`, `flagOffDoesNothing`, `backgroundProcessDoesNothing`, `codeNeverLeavesPhone` (toate cererile către server, jurnalul și fișierele în afara agendei).
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: Familia, trimiterea și citirea pachetelor criptate"`

---

### Task 3: Ecranele

**Files:** Create: `family/FamilySheet.kt`, `family/FamilyCard.kt`. Modify: `ui/Shell.kt` („Mai mult”, foaia, `busy`), `edit/EditSheet.kt` și `edit/EditFields.kt` (căsuța), `agenda/AgendaScreen.kt` (eticheta), șirurile ro și en. Test: `app/src/test/kotlin/ro/latimp/app/family/FamilyScreenTest.kt`.

- Foaia fără familie: numele, „Creează codul de familie”, codul primit, „Intră în familie”. Cu familie: codul, „Copiază invitația”, numele, câți sunt, „Cum e protejat”, „Schimbă codul” și „Ieși din familie”, ambele cu a doua apăsare; una o anulează pe cealaltă.
- Pe Android 13+ codul copiat e marcat ca sensibil în clipboard. „Copiază invitația” rămâne copiere, ca pe site.
- Fără cont: foaia contului, cu motivul de pe site; după conectare se revine la Familie. Nu cere cont pentru a vedea codul deja creat.
- Codul cu alt număr de caractere decât 10: mesajul de pe site. După intrare, dacă nu e nimeni: „Nimeni altcineva nu a intrat încă.”, plus îndemnul de a verifica codul cu cel care l-a trimis.
- Textul „Șterge datele de pe telefon” (cu cont) spune și că se pierde codul de familie, când există unul: `Sync.up` nu îl trimite în cont (din verificarea finală a etapei 3c).
- Starea `Failed`: un rând care spune că termenele se trimit când revine internetul.
- Căsuța „Distribuie cu familia (se văd doar titlul și data)” apare doar cu familie, în afara Abonamentelor; un termen trecut la Abonamente o pierde, ca pe site.
- Cardul din „Mai mult”: cel mult 6 rânduri, „Gestionează”; fără familie, rândul din Instrumente. Codul nu apare pe card.
- Cu aplicația blocată nu se vede nimic; foaia prin `LtSheet`; numele scris rezistă la rotire și la blocare.

- [ ] **Step 1: Capturile de pe site:** foaia fără și cu familie, cod greșit, a doua apăsare, cardul gol și cu rânduri, căsuța, eticheta, noaptea, în `android/docs/ref/4a/`.
- [ ] **Step 2: Testele care pică:** `createShowsCode`, `joinNormalizesCode`, `wrongLengthIsExplained`, `aloneAfterJoinIsExplained`, `noAccountOpensSignInAndReturns`, `rotateNeedsSecondPress`, `leaveNeedsSecondPress`, `checkboxOnlyWithFamily`, `subscriptionLosesShare`, `sharedTagOnCard`, `cardShowsSixRows`, `failedStateIsExplained`, `copyIsMarkedSensitive`, `hiddenWhileLocked`, `flagOffHidesFamily`, `englishTexts`.
- [ ] **Step 3: Run — pică · Step 4: Implementare · Step 5: Run — trece**
- [ ] **Step 6: Commit:** `git commit -m "Kotlin app: ecranele Familiei"`

---

### Task 4: Proba pe emulator

**Files:** Modify: scripturile probei (un pas nou în jobul care are loc), `android/tools/fake-supabase.mjs`.

1. Serverul fals are deja un membru al cărui pachet a fost criptat de codul site-ului, în node, cu un cod cunoscut. Utilizatorul scrie codul, cu litere mici și fără liniuță: vede cardul cu termenul lui.
2. Bifează un termen propriu; pachetul ajuns pe server se decriptează în node cu codul site-ului și conține titlul și data, fără notă și preț.
3. „Ieși din familie”: rândul dispare de pe server, eticheta de pe card.
4. Capturi zi și noapte, comparate cu `android/docs/ref/4a/`.

- [ ] **Step 1: Pașii și rularea · Step 2: Proba completă e verde**
- [ ] **Step 3: Commit:** `git commit -m "Kotlin CI: proba Familiei"`

---

## După 4a

- 4b: Rezolvă (Life Radar, reînnoirea, „Pregătește”, Life Events, pașii pe termen). 4c: rezumatele (săptămâna, luna, anul), istoricul notificărilor și pauza.
- Cadourile distribuite de familie se afișează la etapa 5 (Timp liber), unde stau persoanele; aici doar se trimit și se citesc.
