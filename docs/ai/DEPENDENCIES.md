# DEPENDENCIES — lista aprobată

**Regula:** AI-ul nu adaugă, nu scoate și nu schimbă versiunea niciunei dependențe care nu e aici. O dependență nouă intră doar după ce: (1) verifici că pachetul există pe registrul oficial, cu numele exact, (2) are întreținere activă și licență compatibilă, (3) Marius aprobă, (4) adaugi rândul aici și în `DECISIONS.md`.

Pachetele inventate de AI („slopsquatting”) sunt un risc real: un nume care sună bine poate fi un pachet malițios. Nu instala niciodată un nume pe care nu l-ai găsit în codul existent sau în acest tabel.

## Aplicația mobilă (`mobile/package.json`, npm, versiuni exacte)
| Pachet | Versiune | Rol |
|---|---|---|
| `@capacitor/core`, `@capacitor/android`, `@capacitor/ios` | 7.6.11 | Ambalajul nativ |
| `@capacitor/cli` (dev) | 7.6.11 | Sincronizare proiect nativ |
| `@capacitor/app` | 7.1.2 | Evenimente aplicație (revenire, buton înapoi) |
| `@capacitor/haptics` | 7.0.5 | Vibrații scurte |
| `@capacitor/local-notifications` | 7.0.7 | Memento-uri locale |
| `@capacitor/push-notifications` | 7.0.7 | FCM |
| `@capgo/capacitor-updater` | 7.53.0 | Actualizări web în aplicație |
| `@supabase/supabase-js` | 2.45.4 | Client Supabase |
| `@capacitor/assets` (dev) | 3.0.5 | Pictograme și ecran de pornire |

## Client web (CDN)
| Pachet | Versiune | Sursă |
|---|---|---|
| `@supabase/supabase-js` | 2.45.4 | `cdn.jsdelivr.net`, cu `integrity="sha384-…"` |
| Plus Jakarta Sans | — | Local, `fonts/` (licență OFL) |

## Funcțiile Supabase (Deno, importuri `npm:`)
| Pachet | Versiune | Folosit în |
|---|---|---|
| `@supabase/supabase-js` | 2.45.4 | Toate funcțiile |
| `web-push` | 3.6.7 | `send-reminders` |
| `nodemailer` | 7.0.7 | `send-reminders` |
| `jose` | 5.9.6 | `ota-sign` |

## Unelte de build și test (nu ajung la utilizatori)
| Unealtă | Rol |
|---|---|
| Node 22, Java 21 (Temurin), Android SDK | Build Android (`android.yml`) |
| esbuild | Minificare (`min_web.py`) |
| Python 3 + Playwright, Chromium | Teste (`src/tests`) |
| Postgres 17 | Proba de restaurare din `backup.yml` |
| GitHub Actions: `actions/checkout@v4`, `actions/setup-node@v4`, `actions/setup-java@v5` | CI |

## Inventar pentru securitate
Acest tabel ține loc de listă de componente (SBOM) simplă. Când apare o vulnerabilitate într-unul din pachete, caută-l aici ca să știi unde e folosit. Un SBOM generat automat (CycloneDX) se poate face cu `npx @cyclonedx/cyclonedx-npm` în `mobile/` dacă va fi cerut.
