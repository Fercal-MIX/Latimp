# CONSTRAINTS — ce nu atinge AI-ul

Lista neagră. Dacă o cerere te obligă să atingi ceva de aici, **te oprești și întrebi** pe Marius, cu motivul. „Nu atinge” înseamnă: nu edita, nu șterge, nu muta, nu regenera.

## Fișiere
| Fișier / dosar | De ce |
|---|---|
| `index.html`, `sw.js`, `i18n-en.js`, `admin.html`, `manifest.webmanifest`, paginile `*.html` din rădăcină | Sunt rezultatul build-ului. Se schimbă doar prin `src/parts/` + build. |
| `mobile/debug.keystore`, `mobile/google-services.json` | Cheia de semnare de test și configurarea Firebase. O schimbare rupe instalările și notificările existente. |
| `.github/workflows/android.yml` (pașii de semnare, secretele `PLAY_*`) | Semnează pachetul pentru Google Play. O greșeală blochează actualizările pe telefoane. |
| `.github/workflows/backup.yml` | Copia zilnică criptată a bazei de date. |
| `.github/workflows/keepalive.yml` | Ține proiectul Supabase pornit pe planul gratuit. |
| `src/supabase/migrations/*.sql` deja aplicate | Istoricul bazei de date. O migrare greșită se repară cu una **nouă**, niciodată prin editarea celei vechi. |
| `src/parts/q7l.html` (textele legale) și `src/site/legal.json` | Termeni, confidențialitate, rambursare. Se schimbă doar la cererea explicită a lui Marius. |
| Ramurile `ota`, `play-aab` și versiunea `ota-latest` | Actualizările care ajung pe telefoane. |

## Dependențe
- Nicio bibliotecă nouă (npm, CDN, Deno) fără un rând aprobat în `DEPENDENCIES.md`.
- Versiunile fixate rămân fixate: Capacitor `7.6.11`, `@capgo/capacitor-updater 7.53.0`, `supabase-js 2.45.4` (cu `integrity` pe CDN). Nu le „actualiza” din proprie inițiativă.
- Nu înlocui JavaScript-ul simplu cu un framework (React, Vue, TypeScript în client etc.).

## Logică
- **Criptarea familiei** (`src/parts/q4b.html`: PBKDF2 120.000 iterații, sare `buzunar-fam-k1`/`-h1`, AES-GCM). Orice schimbare face datele familiilor existente imposibil de citit.
- **Hash-ul codurilor** de invitație (`q5a2.html`, sare `latimp-inv-h1`) și al PIN-ului (`q5c.html`). Aceeași problemă.
- **Cheia `buzunar.v`** din `localStorage` și forma stării salvate (`save()`/`store()` din `q2.html`). Datele oamenilor stau acolo.
- **Ordinea părților din `src/build.sh`.** Funcțiile sunt extinse prin înveliș; dacă muți o parte, se pierde comportament fără nicio eroare.
- **Verificarea acordului AI** din funcția `ai` (`ca` > 0, altfel 403) și plafoanele `ai_take_srv`. Fără ele trimitem date la un serviciu extern fără acord și fără limită de cost.
- **Ștergerea contului** (`delete-account`) și dezabonarea (`unsubscribe`): obligații legale (GDPR, e-mail).
- **Retragerea în 14 zile** (`request_withdrawal`, `q8d`/`q8e`): obligație legală pentru vânzarea la distanță.
- **Politicile RLS** din Supabase. Nicio tabelă nouă fără RLS pornit.

## Acțiuni
- Nu face `git push --force` pe `main`. Nu rescrie istoria.
- Nu rula nimic pe baza de date reală în afara verificărilor din `src/supabase/tests/` (care se anulează singure).
- Nu rula scanări de securitate pe site-ul public sau pe Supabase real.
- Nu pune chei, parole sau tokenuri în cod, în teste sau în aceste documente. Depozitul este **public**.
- Nu schimba culorile, bara de jos sau animațiile de bază fără cerere explicită (Marius a respins deja o bară reproiectată).
