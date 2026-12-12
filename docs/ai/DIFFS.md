# DIFFS — jurnalul schimbărilor aprobate

Un rând pentru fiecare schimbare aprobată și publicată. Istoria completă e în `git log`; aici stă ce nu se vede în git: **cine a aprobat, cu ce dovadă, cu ce model.** Rândurile noi sus.

| Data | Commit | Versiune | Ce s-a schimbat | Aprobat de | Dovada (teste / verificare) | Model |
|---|---|---|---|---|---|---|
| 2026-12-12 | (acest PR) | — | Fișierele de context AI (`CLAUDE.md`, `AGENTS.md`, `docs/ai/*`). Doar documentație. | în așteptare | Fără cod schimbat; build-ul nu e atins. | Claude (vezi `MODELS.md`) |
| 2026-12-06 | `5eb07f0` | 1.33 | Copia zilnică criptată a bazei, cu probă de restaurare. | Marius | Workflow `backup.yml` | nenotat |
| 2026-12-06 | `b49d574` | 1.33 | Pregătire Google Play (Android 16, API 36). | Marius | Build `android.yml` | nenotat |
| 2026-12-06 | `54ddf3b` | 1.32 | Reorganizare pagini; Rezolvă, Amână, Weekly Briefing, Life Events, Life Inbox, widget. | Marius | Teste + verificare pe telefon | nenotat |
| 2026-12-05 | `30bbbf2` | 1.31 | Reparațiile de securitate (PIN, SRI, CSP). | Marius | Teste | nenotat |
| 2026-12-04 | `be5f315` | 1.26 | Conformitate înainte de lansare (vârstă, AI, cookie-uri). | Marius | Teste | nenotat |

Rândurile dinainte de 12.12.2026 sunt reconstituite din `git log`; aprobarea și modelul nu au fost notate atunci.

## Cum găsești un commit
```bash
git log --oneline --grep "1.32"
git show --stat <hash>
```
