# HANDOVER — unde am rămas

Fișierul viu. Îl citește prima orice sesiune nouă de AI și îl actualizează ultima, înainte să se încheie. Ține-l scurt: doar starea de acum; istoria merge în `DIFFS.md`.

**Ultima actualizare:** 2026-12-12

## Starea
- **Versiunea publicată:** 1.33 (pregătită pentru Google Play, Android 16 / API 36, minSdk 24). Pe web: 1.32+.
- **Ramura principală:** `main` (aplicația). `ota` = pachetele de actualizare, `play-aab` = pachetul pentru Play.
- **Plățile:** pregătite, dar oprite (aplicația e gratuită în test).
- **AI în aplicație:** pornit din panou, cu plafoane; modelul din secretul `AI_MODEL`.

## Ce s-a făcut ultima dată
- 2026-12-12: fișierele de context AI (`CLAUDE.md`, `AGENTS.md`, `docs/ai/`), plus verificarea legală a lor.
- 2026-12-06: 1.32 (reorganizare, Rezolvă, Amână, Weekly Briefing, Life Events, Life Inbox, widget Android), 1.33 (Play), copia zilnică criptată.

## Ce urmează
Primul rând nebifat din `ROADMAP.md` (acum: **R1**, repararea `runt.sh`).

## În așteptare de la Marius
- Acordul scris pentru pentestul Shannon (doar pe copie locală).
- Decizia pe propunerea de redesign (bara de jos originală rămâne, oricum).

## Capcane de știut
- Ordinea părților din `src/build.sh` contează (funcțiile sunt extinse prin înveliș).
- `src/tests/runt.sh` are o cale de sesiune veche (vezi `BUGS.md`).
- Migrările din depozit încep pe 4.12.2026; schema mai veche e doar în Supabase.
- Pushul pe `main` care atinge `index.html`, `i18n-en.js` sau `mobile/` pornește build-ul Android și publică o actualizare pe telefoane.
- Rulările lungi (suita completă, build-uri) merg pe calculatorul lui Marius; după 2 minute fără răspuns, în cloud.

## Cum predai
La sfârșitul sesiunii: actualizează „Starea”, „Ce s-a făcut”, „Ce urmează”; adaugă rândurile în `DIFFS.md`, `BUGS.md`, `MODELS.md`; actualizează graful.
