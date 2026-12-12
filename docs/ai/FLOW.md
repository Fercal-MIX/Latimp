# FLOW — cum circulă datele utilizatorului

Folosit și ca bază pentru registrul de prelucrări GDPR (ce date, unde, de ce, cine le primește). Dacă adaugi un drum nou de date, desenează-l aici în aceeași schimbare.

## Imaginea de ansamblu
```mermaid
flowchart LR
  U[Utilizator] --> APP[Aplicația<br/>web sau Android]
  APP <--> LS[(Telefon / browser<br/>localStorage buzunar.v)]
  APP -- token Auth --> SB[(Supabase Frankfurt<br/>Postgres + RLS)]
  APP -- text/poză + acord --> AIF[funcția ai]
  AIF -- prompt --> ANT[API Anthropic]
  APP -- fișiere --> ST[(Storage attachments)]
  APP -- cod familie, criptat în client --> FB[(family_blobs)]
  CRON[pg_cron 5 min] --> SR[send-reminders]
  SR --> WP[Web Push]
  SR --> FCM[Firebase FCM]
  SR --> SMTP[E-mail SMTP]
  CAL[Calendar extern] -- link secret --> CF[funcția calendar]
  CF --> SB
  GH[GitHub Actions main] -- OIDC --> OTA[ota-sign] --> APP
```

## Autentificare
1. Fără cont: totul stă local în `localStorage` (`buzunar.v`). Nimic nu pleacă la server.
2. Cont: e-mail cu cod/link (`signInWithOtp`) sau Google (`signInWithOAuth`). Supabase Auth dă un token JWT.
3. Fiecare cerere spre baza de date merge cu tokenul; RLS lasă fiecare utilizator să-și vadă doar rândurile lui.
4. Funcțiile de pe server verifică tokenul (`auth.getUser`), cu excepția `send-reminders` (secret cron), `calendar` (cod secret din link), `unsubscribe` (semnătură HMAC) și `ota-sign` (OIDC GitHub).
5. Panoul de administrare: cont de administrator + PIN verificat pe server (`admin_call`).

## Starea
- Sursa de adevăr este starea locală. `save()` scrie local, apoi împinge în `user_state` dacă există cont. La pornire, `onRemote` unește ce vine de pe server cu ce e local.
- Accesul la funcții (plan, probă, mod gratuit) se calculează pe server (`get_my_access`) și se ține minte local; `can()` decide în interfață.

## Drumurile de date, pe rând
| Drum | Date | Unde ajung | Temei / control |
|---|---|---|---|
| Sincronizare | Termene, bani, setări | `user_state` (Frankfurt) | Contul utilizatorului; ștergere prin `delete-account` |
| Familie | Datele comune | `family_blobs`, **criptate AES-GCM în client** | Doar cine are codul familiei le poate citi |
| AI | Textul cerut, opțional o poză (doc.) | Funcția `ai` → API Anthropic (SUA) | Acord explicit în aplicație (`ca`), plafoane pe zi/lună/utilizator; AI se poate opri din panou |
| Memento-uri | Titlul și ora memento-ului, endpoint push / token FCM / e-mail | `reminders`, `push_subs`, `fcm_tokens` → Web Push, Firebase (Google), SMTP | Pornite de utilizator; dezabonare dintr-un clic |
| Atașamente | Fișiere încărcate | Storage `attachments` | Șterse odată cu contul |
| Calendar | Termenele | Funcția `calendar` → calendarul ales de utilizator | Link secret, doar amprenta e pe server |
| Locuri și vreme | Zona aproximativă | `near_*`, `wx_*` → Photon/OpenStreetMap, serviciul meteo | Cerute prin server (start/poll) |
| Erori și statistici | Mesaj de eroare, contoare | `app_errors`, `usage_stats` | Fără conținutul termenelor |
| Plăți | Starea abonamentului | `entitlements`, magazinul (Google Play) | Retragere în 14 zile (`request_withdrawal`) |

## Ce NU trimitem
- Nu trimitem la AI nimic fără data acordului.
- Datele familiei nu ajung necriptate pe server.
- Codul secret al calendarului și codul familiei nu sunt stocate (doar amprente).
