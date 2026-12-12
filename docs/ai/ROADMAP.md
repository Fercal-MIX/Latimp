# ROADMAP — sarcini mici, una pe cerere

**Regula:** o cerere către AI = un singur rând de aici. Fiecare rând are o țintă care se poate verifica. Dacă un rând pare mare, îl spargi în rânduri mai mici înainte să începi. Când e gata: bifează, scrie commitul și mută-l la „Gata”.

Format: `[ ] ID · ce · fișierele probabile · cum verifici`

## Acum (înainte de Google Play)
- [ ] **R1** · Repară `src/tests/runt.sh` să ruleze din dosarul lui, nu dintr-o cale de sesiune veche · `src/tests/runt.sh` · `bash src/tests/runt.sh 1` merge din orice dosar.
- [ ] **R2** · Adaugă în depozit migrările pentru schema dinainte de 4.12.2026 (exportate din Supabase) · `src/supabase/migrations/` · o bază goală + toate migrările = schema reală (comparare `pg_dump --schema-only`).
- [ ] **R3** · Registrul de prelucrări GDPR (art. 30), pornind de la `FLOW.md` · document nou, în afara codului · fiecare rând din tabelul de drumuri are scop, temei, termen de păstrare, destinatar.
- [ ] **R4** · Registrul incidentelor de securitate (GDPR art. 33(5)) · document nou · există, chiar dacă e gol.
- [ ] **R5** · Verifică acordurile de prelucrare (DPA) cu Supabase, Anthropic, Google (Firebase), furnizorul SMTP · — · link sau copie pentru fiecare.

## Apoi (magazine și plăți)
- [ ] **R6** · Sign in with Apple (obligatoriu pe iOS dacă există Google) · `q7x.html` / `q7s.html` · conectare reușită pe un iPhone de test.
- [ ] **R7** · Mută pe server verificarea recompenselor de recomandare și a accesului temporar · `q4c.html`, funcție RPC nouă · test: un client modificat nu își poate da singur zile.
- [ ] **R8** · Plăți reale în Google Play (produse, verificare pe server) · `q8d`/`q8e`, `entitlements` · cumpărare de test în Play Console.
- [ ] **R9** · Build iOS cu Capacitor · `mobile/` · aplicația pornește în TestFlight.
- [ ] **R10** · Ideile de rezervă (fără AI) și în engleză · `q6d.html` · în engleză nu apare text românesc.

## Securitate și conformitate
- [ ] **R11** · Pentest Shannon pe copie locală + Supabase de test · — · **doar cu acordul scris al lui Marius** (cerut pe 5.12, fără răspuns).
- [ ] **R12** · SBOM generat automat (CycloneDX) pentru aplicația Android, în workflow · `android.yml` · fișier `sbom.json` atașat la fiecare build. Necesar legal din dec. 2027 (Cyber Resilience Act), dacă aplicația intră în domeniu.
- [ ] **R14** · Verifică mesajul „vorbești cu un AI” la ideile, cadourile și citirea din poză (AI Act art. 50, în vigoare din 2 aug. 2026) · `q3b.html`, ecranele cu idei AI · mesajul apare înainte de primul răspuns AI.
- [ ] **R15** · Procedura scrisă pentru vulnerabilități exploatate: cui raportezi în 24h/72h (Cyber Resilience Act, din 11 sept. 2026) · document nou · pașii și contactul CERT-RO/DNSC notați.
- [ ] **R13** · Proces de raportare a vulnerabilităților (pagină `security.txt` + adresă de contact) · `src/site/` · `/.well-known/security.txt` răspunde.

## Gata
- [x] 1.33 — pregătire Google Play (`b49d574`)
- [x] 1.32 — reorganizare pagini și funcții noi (`54ddf3b`)
- [x] Copie zilnică criptată (`5eb07f0`)
- [x] Fișierele de context AI (acest PR)
