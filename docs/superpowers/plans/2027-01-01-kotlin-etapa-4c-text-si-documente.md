# LaTimp Kotlin, etapa 4c: adăugarea din text și documentele atașate — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** un termen se poate completa dintr-un rând scris („RCA 12 martie 450 lei”), iar la un termen salvat se pot atașa polița sau contractul, deschise de pe orice telefon cu același cont.

**Architecture:**
- `QuickAdd` în `:core`, cu oracol din site, ca `Inbox`. Rândul de text stă în formularul „Termen nou”.
- `Attachments` în `:app` vorbește cu Supabase Storage (coșul privat `attachments`, dosarul contului) prin `Supa`; lista rămâne în termen, câmpul `att`, ca pe site.

**Tech Stack:** cel din 4b. Nicio bibliotecă nouă; selectorul de fișiere al sistemului, fără permisiuni.

**Spec:** `docs/superpowers/specs/2026-12-16-kotlin-native-android-design.md`. Predecesor: `docs/superpowers/plans/2026-12-26-kotlin-etapa-4b-primul-termen-si-rezumate.md`.

## Global Constraints

- **Rămân în vigoare toate constrângerile din etapele 1–4b.**
- **Site-ul e modelul; ultima definiție câștigă:** `q3c.html:187-222` și `q3b.html:29-31` (din text), `q3c.html:226-248` și `q7x.html:22-46` (documentele), `q3c.html:126` (eticheta cu agrafă).
- **Coșul (verificat pe 26 decembrie):** privat, 5 242 880 de octeți, tipuri jpeg, png, webp, heic, pdf; fiecare cont scrie, citește și șterge doar în dosarul lui, `<user_id>/<32 cifre hex>`. Identificatorul e generat pe telefon cu `SecureRandom`.
- Numele fișierului și conținutul nu intră în jurnal sau în mesajele de eroare. Copia micșorată a pozei și fișierul descărcat stau doar în memorie sau în `cacheDir`, șterse după folosire.
- Limita de documente vine din panou (`plans.limits.attachments_max`), altfel 3. `gate` rămâne pentru etapa 6 (`shortcut:`).
- **„Din poză” trece la etapa 5**, împreună cu restul funcțiilor de inteligență artificială: serviciul e oprit din panou, deci azi nu îl vede nimeni nici pe site.

## Review Focus

1. **Încărcarea întreruptă** (rotire, blocare, ieșire din aplicație, sesiune expirată, schimbarea contului, termen șters între timp): niciun document pe jumătate în termen, niciun fișier fără stăpân pe server fără să se încerce ștergerea. Test în Task 2.
2. **Un termen șters definitiv își ia și documentele de pe server;** „Anulează” le păstrează. Pe site rămân pe server fără ca omul să le mai poată vedea: abatere de spus. Ștergerea neizbutită se reține și se reia. Test în Task 2.
3. **Documentul se deschide doar cu contul lui:** alt cont pe același telefon vede numărul de documente, dar nu primește adresa. Test în Task 2.
4. **Fișier fals sau prea mare:** tip declarat greșit, 0 octeți, exact 5 MB, poză de 100 de megapixeli, HEIC. Mesaj clar, fără blocaj sau memorie epuizată. Test în Task 2.
5. **Text cu mai multe sume sau date, fără diacritice, cu cedilă, „29 februarie”, „in 2 luni” pe 31.** Test în Task 1.

---

### Task 1: „Adaugă din text”

**Files:** Create: `android/core/src/main/kotlin/ro/latimp/core/QuickAdd.kt`, `app/.../edit/QuickAddBox.kt`. Modify: `edit/EditSheet.kt`, `android/tools/web-fixtures.mjs`, șirurile ro și en. Test: `core/.../QuickAddTest.kt`, `app/.../edit/QuickAddTest.kt`.

**Interfaces — Produces:** `object QuickAdd { data class Found(val g: String, val t: String, val n: String, val d: LocalDate?, val p: Double?); fun parse(raw: String, today: LocalDate): Found; fun draft(f: Found, today: LocalDate): JsonObject }`. Regulile comune cu `Inbox` (luni, diacritice) se refolosesc doar dacă dau exact același rezultat ca site-ul.

- [ ] **Step 1: Testele care pică:** `quickAddMatchesWebOracle`, `boxOnlyOnNewItem`, `fillsTheFormAndSaysCheck`, `missingDateSaysSo`, `emptyTextSaysSo`, `typedTextSurvivesRotationAndLock`, `keyboardDoneFills`, `englishTexts`
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin: termen completat dintr-un rând de text"`

---

### Task 2: Documentele atașate

**Files:** Create: `app/.../attach/Attachments.kt`, `app/.../attach/AttachBox.kt`. Modify: `cloud/Supa.kt` (Storage: încărcare, adresă semnată, ștergere), `edit/EditSheet.kt`, `agenda/AgendaScreen.kt` (eticheta), `data/AppState.kt` sau locul unde se termină „Anulează”, `cloud/ConfigCache.kt` (limita), `android/tools/fake-supabase.mjs`, șirurile ro și en. Test: `AttachmentsTest.kt`, `AttachBoxTest.kt`.

- Adăugarea: selectorul sistemului (`OpenDocument`, PDF și imagini); poza se micșorează la 1600 px, JPEG 85, cu orientarea păstrată și fără locația din poză; PDF-ul pleacă neschimbat. Se salvează pe loc în termen, fără să atingă ce e nesalvat în formular.
- Deschiderea: adresă semnată de 120 de secunde, deschisă în browser, ca pe site; fără internet, mesajul site-ului.
- Fără cont: textul site-ului și „Conectează-te”, cu întoarcere în formular.
- Ștergerea: „Scoate” și ștergerea definitivă a termenului; lista celor neizbutite, pe cont, se reia la deschidere și la revenirea rețelei.

- [ ] **Step 1: Testele care pică:** `uploadAddsToItemAndCloud`, `photoIsShrunkUprightWithoutLocation`, `rejectsTypeAndSize`, `limitFromPanel`, `interruptedUploadLeavesNothing`, `itemDeletedDuringUploadRemovesFile`, `removeDeletesFile`, `deletedItemDeletesFilesAfterUndo`, `undoKeepsFiles`, `failedDeleteIsRetried`, `otherAccountCannotOpen`, `offlineOpenSaysSo`, `signedOutOffersSignIn`, `draftKeptWhileAttaching`, `tagOnCard`, `hiddenWhileLocked`, `englishTexts`
- [ ] **Step 2: Run — pică · Step 3: Implementare · Step 4: Run — trece**
- [ ] **Step 5: Commit:** `git commit -m "Kotlin app: documentele atașate"`

---

### Task 3: Proba pe emulator

1. „RCA 12 martie 450 lei” completează formularul; după salvare termenul e pe disc.
2. O poză și un PDF se atașează prin selectorul sistemului, ajung pe serverul fals în dosarul contului, rămân după repornire și se deschid.
3. Termenul șters: fișierele dispar de pe serverul fals după ce trece „Anulează”.
4. Capturi zi și noapte, comparate cu site-ul.

- [ ] **Step 1: Pașii și rularea · Step 2: Proba completă e verde**
- [ ] **Step 3: Commit:** `git commit -m "Kotlin CI: proba textului rapid și a documentelor"`
