# MODELS — ce model AI a construit ce

Nicio lege nu cere acest fișier. E util ca să știi, când apare o problemă, ce sesiune și ce model a scris codul, și ca dovadă a contribuției tale umane (deciziile și verificările sunt ale tale; vezi `DECISIONS.md` și `DIFFS.md`).

## Modelul folosit **în aplicație** (de utilizatori)
| Unde | Model | Unde se schimbă |
|---|---|---|
| Funcția `ai` (idei, cadouri, plan, citire din poză) | implicit `claude-haiku-5-5` | Secretul `AI_MODEL` din Supabase |

Când schimbi modelul din aplicație, notează aici data și motivul: un alt model poate răspunde în alt format.

## Modelele folosite **la scrierea codului**
| Perioada | Subsistem | Unealtă | Model | Note |
|---|---|---|---|---|
| 2026-12-12 | Fișierele de context AI | Claude Code (proiect claude.ai) | de completat de Marius | Doar documentație |
| până la 2026-12-12 | Tot codul (client, funcții server, CI) | Claude (proiectul claude.ai, apoi Claude Code) | nenotat | Modelele exacte nu au fost înregistrate. |

## Cum completezi
- Un rând pe subsistem sau pe versiune, nu pe fiecare commit.
- Modelul exact (de exemplu `claude-opus-5-5`), nu doar „Claude”.
- Dacă două modele au lucrat la aceeași parte, scrie-le pe amândouă.
