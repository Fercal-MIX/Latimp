# ARCHITECTURE — harta aplicației

Stare: versiunea 1.33 (pachetul `mobile/package.json`), decembrie 2026. Harta detaliată, funcție cu funcție, e graful graphify al proiectului (`graf/graph.html`, `GRAPH_REPORT.md` în fișierele proiectului).

## Stiva
| Strat | Ce folosim |
|---|---|
| Client | Un singur fișier HTML: JavaScript simplu + CSS, fără framework. Construit din `src/parts/q*.html`. |
| Web | PWA pe GitHub Pages (`fercal-mix.github.io/Latimp`), service worker `sw.js`, manifest. |
| Mobil | Capacitor 7 (`mobile/`): Android acum, iOS pregătit. Cod nativ propriu în `mobile/native` (widget, partajare). Actualizări web în aplicație prin `@capgo/capacitor-updater`, pachet semnat. |
| Server | Supabase, regiunea Frankfurt: Postgres cu RLS, Auth, Storage, Edge Functions (Deno), pg_cron, Vault. |
| Servicii externe | API AI (Anthropic, prin funcția `ai`), Firebase Cloud Messaging, Web Push (VAPID), SMTP pentru e-mail, Photon/OpenStreetMap (locuri), Google Calendar/iCal (export). |
| Build | `src/build.sh` (lipește părțile, verifică sintaxa cu node), `src/build_web.sh` (PWA, pagini legale, admin), `src/min_web.py` (esbuild). |
| CI | GitHub Actions: `android.yml` (APK/AAB + pachet OTA), `backup.yml` (copie zilnică criptată), `keepalive.yml`. |
| Teste | Playwright în Python (`src/tests/t*.py`, `fake_sb.js` simulează Supabase), SQL în `src/supabase/tests/`. |

## Componente (părțile din `src/parts/`, în ordinea din `build.sh`)
| Părți | Rol |
|---|---|
| `q1` | HTML de bază, CSS, constante. |
| `q2` | Starea aplicației, `save()` / `store()` / sincronizare, `render()`. |
| `q3a`–`q3c` | Termene: formular (`drawItem`), export ICS/CSV/Google Calendar, citire din poză cu AI. |
| `q4a1`–`q4c` | Bani și abonamente, familie criptată, recomandări și zile bonus. |
| `q5a`–`q5j` | Coduri de invitație, PIN/biometrie, memento-uri, pornire, profil, foi de jos. |
| `q7*` | Cont (e-mail OTP, Google), acces și planuri (`can()`), push, panou, familie pe web, texte legale, atașamente, sondaje. |
| `q8*` | Extinderi 1.24–1.32: memento-uri programate (`remPlan`), retragere 14 zile, animații, categorii, meniul Mai mult. |
| `q9n`–`q9x` | Notificări native/FCM, actualizări, funcțiile 1.32 (Rezolvă, Amână, Weekly Briefing, Life Events, Life Inbox). |
| `q6`, `q6d` | Traducerea în engleză (dicționarul ajunge în `i18n-en.js`). |
| `q5b` | Ultima: pornirea aplicației (`boot`). |

Panoul de administrare: `src/admin_panel.html` → `admin.html`, toate datele prin `public.admin_call` (doar administratori, PIN verificat pe server).

## Funcțiile de pe server (`src/supabase/functions/`)
| Funcție | Ce face | Cine o cheamă |
|---|---|---|
| `ai` | Idei, cadouri, plan, citire din poză. Cere acord (`ca`), verifică plafoanele (`ai_take_srv`). | Aplicația, cu tokenul utilizatorului |
| `send-reminders` | Memento-uri prin Web Push, FCM și e-mail. | pg_cron la 5 minute, cu `x-cron-secret` |
| `calendar` | Fluxul iCal la care se abonează calendarele. | Calendarul extern, cu cod secret în link |
| `delete-account` | Șterge contul, fișierele și datele (în cascadă). | Aplicația |
| `unsubscribe` | Dezabonare de la e-mail dintr-un clic (HMAC, doar POST). | Linkul din e-mail |
| `ota-sign` | Semnează manifestul actualizărilor. | Doar workflow-ul Android de pe `main` (OIDC GitHub) |

## Baza de date (schema `public`, tabelele folosite din cod)
| Tabelă | Conținut |
|---|---|
| `user_state` | Starea aplicației sincronizată pe cont (termene, bani, setări). |
| `family_blobs` | Datele familiei, **criptate în client** (serverul nu le poate citi). |
| `entitlements` | Planul, perioada de probă, zilele bonus. |
| `reminders`, `push_subs`, `fcm_tokens`, `mail_optout` | Memento-uri programate și canalele de livrare. |
| `calendar_feeds` | Amprentele linkurilor de calendar. |
| `referral_uses`, `invite_codes` / `invite_redemptions` | Recomandări și coduri de invitație. |
| `polls`, `poll_votes`, `poll_guest_votes` | Sondaje (inclusiv vot fără cont, `vot.html`). |
| `app_config` | Configurația din panou (AI pornit/oprit, prețuri, A/B, planuri). |
| `usage_stats`, `app_errors`, `reports` | Statistici anonime, erori, rapoarte de la utilizatori. |
| Storage: `attachments`, `report-shots` | Documente atașate, capturi din rapoarte. |
| Schema `private` | `ota_pub`, plafoane AI, funcții interne. Nu e expusă prin API. |

Funcțiile RPC folosite de aplicație: `get_my_access`, `start_trial`, `my_purchases`, `request_withdrawal`, `set_reminders`, `claim_reminders`, `register_fcm`, `redeem_invite`, `redeem_referral`, `get_my_referral_code`, `near_start`/`near_poll`, `wx_start`/`wx_poll`, `open_poll`/`find_poll`/`vote_poll`, `push_config`, `am_i_admin`, `note_delivered`.

Migrările din depozit (`src/supabase/migrations/`) încep din 4 decembrie 2026; schema mai veche e documentată în `knowledge/claude/latimp-lansare-servicii.md` și `latimp-admin.md` din fișierele proiectului.
