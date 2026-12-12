# ENV.template — ce secrete are aplicația, pe înțeles

**Niciun secret nu se scrie în depozit** (depozitul e public). Aici e doar lista: numele, la ce folosește, unde stă și ce se strică dacă lipsește. Valorile le are doar Marius.

## Secretele funcțiilor Supabase (Supabase → Edge Functions → Secrets)
| Nume | La ce folosește | Dacă lipsește |
|---|---|---|
| `SUPABASE_URL` | Adresa proiectului. Pusă automat de Supabase. | Funcțiile răspund „config”. |
| `SUPABASE_SERVICE_ROLE_KEY` | Cheia cu drepturi depline, folosită doar pe server. Pusă automat. **Nu ajunge niciodată în aplicație.** | Funcțiile nu pot citi/scrie. |
| `AI_API_KEY` | Cheia pentru serviciul AI (Anthropic). | AI oprit; aplicația folosește ideile locale. |
| `AI_MODEL` | Modelul AI folosit (implicit `claude-haiku-5-5`). Opțional. | Se folosește modelul implicit. |
| `FCM_SERVICE_ACCOUNT` | Contul de serviciu Firebase (JSON) pentru notificările pe Android. | Fără notificări de la server pe Android. |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASS` | Serverul de e-mail pentru memento-uri. | Fără memento-uri pe e-mail (restul merge). |

## Secretele din Vault (Supabase → Vault), folosite din SQL
| Ce | La ce folosește |
|---|---|
| Secretul cron (`x-cron-secret`) | Doar pg_cron poate porni `send-reminders`. |
| Cheile VAPID | Notificările web push. |
| Cheia HMAC de dezabonare | Semnează linkurile din e-mail. |
| Cheia privată OTA (`ota_key`) | Semnează actualizările. Generată de `ota-sign` la prima folosire. |

## Secretele GitHub (Settings → Secrets and variables → Actions)
| Nume | La ce folosește |
|---|---|
| `PLAY_UPLOAD_KEYSTORE` | Cheia de încărcare în Google Play (fișier, base64). Pierderea ei cere procedura de resetare la Google. |
| `PLAY_KEYSTORE_PASSWORD`, `PLAY_KEY_ALIAS`, `PLAY_KEY_PASSWORD` | Parola și numele cheii de mai sus. |
| `SUPABASE_DB_URL` | Legătura cu baza de date pentru copia zilnică (`backup.yml`). |

## Valori publice (pot sta în cod)
| Ce | De ce e sigur |
|---|---|
| Adresa proiectului Supabase și cheia publică `sb_publishable_…` | Sunt făcute să fie publice; protecția o dă RLS. |
| `mobile/google-services.json` | Identificatorii publici Firebase pentru aplicație. |
| Cheia publică OTA din cod | Doar verifică semnătura. |

## Dacă o cheie a scăpat
1. Schimb-o imediat în locul unde stă (tabelele de mai sus).
2. Pentru `SUPABASE_SERVICE_ROLE_KEY`: Supabase → Settings → API → regenerare.
3. Scrie ce s-a întâmplat în `BUGS.md`. Dacă au fost expuse date personale, ai 72 de ore să anunți ANSPDCP (GDPR art. 33).
