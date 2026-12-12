# CHECKLIST — dovezi înainte să aprobi o schimbare făcută de AI

Nu aprobi o schimbare pentru că „AI-ul zice că merge”. Aprobi când fiecare rând de mai jos are o dovadă (o ieșire de comandă, o captură, un test verde). Pune dovada în descrierea PR-ului sau în rândul din `DIFFS.md`.

## 1. Înainte de cod
- [ ] Schimbarea are un singur rând din `ROADMAP.md` (o funcție, nu trei).
- [ ] Am căutat în graf funcțiile atinse și vecinii lor (`toast`, `save`, `render`, `closeSheet`, `openSheet`, `can` au peste 30 de legături: orice schimbare la ele e riscantă).
- [ ] Nimic din `CONSTRAINTS.md` nu e atins.

## 2. Build
- [ ] `bash src/build.sh` → afișează `syntax ok` și `built … bytes`.
- [ ] `bash src/build_web.sh` → fără erori; `src/web/index.html` există.
- [ ] Nicio dependență nouă (`git diff mobile/package.json` gol, niciun `npm:`/CDN nou), sau rândul e aprobat în `DEPENDENCIES.md`.

## 3. Teste
- [ ] Testele legate de schimbare: `bash src/tests/runt.sh <numere>` → toate `OK`.
- [ ] Pentru o schimbare la `save`/`render`/pornire/memento-uri: suita completă (pe calculatorul lui Marius; în cloud dacă nu răspunde în 2 minute).
- [ ] O funcție nouă are cel puțin un test nou în `src/tests/`.
- [ ] O schimbare la memento-uri pe server: `src/supabase/tests/reminders.sql` rulat în SQL Editor (se anulează singur).

## 4. Verificare de mână (2 minute)
- [ ] Aplicația pornește, fără erori în consolă.
- [ ] Funcția schimbată merge pe ecran îngust (telefon) și lat.
- [ ] Modul întunecat și limba engleză arată corect (textele noi au traducere în `q6d.html`).
- [ ] Datele vechi se încarcă (deschide cu o stare salvată anterior; cheia `buzunar.v` nu s-a stricat).
- [ ] Fără cont: totul merge local, nimic nu pleacă la server.

## 5. Securitate și date
- [ ] Niciun secret în diff (`git diff | grep -iE "key|secret|token|password|sb_secret"` — doar valori publice).
- [ ] Un drum nou de date personale e desenat în `FLOW.md`.
- [ ] O tabelă nouă are RLS pornit și politici.
- [ ] Nimic nou trimis la AI fără acordul utilizatorului.

## 6. Verificarea „halucinațiilor”
- [ ] Fiecare funcție, tabelă sau RPC pe care codul nou îl cheamă există deja (caută-l cu `grep -rn` în `src/`).
- [ ] Fiecare API de browser/Capacitor folosit există în versiunea fixată (Capacitor 7).
- [ ] Ce a afirmat AI-ul că a testat chiar apare în ieșirea comenzii.

## 7. După aprobare
- [ ] Rând în `DIFFS.md` (commit, ce, dovada).
- [ ] Rând în `MODELS.md` (modelul folosit).
- [ ] `HANDOVER.md` actualizat.
- [ ] Graful actualizat.
- [ ] Publicare: copiez `src/web/{index.html,manifest.webmanifest,sw.js}` în rădăcină, apoi push pe `main` (pornește build-ul Android).
