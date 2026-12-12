# DECISIONS — de ce am ales așa

Format: data · decizia · **de ce** · ce am respins. Adaugă rânduri noi sus. Deciziile dinainte de 12.12.2026 sunt reconstituite din istoricul git și din notele proiectului; data e cea a primei apariții.

| Data | Decizie | De ce | Respins |
|---|---|---|---|
| 2026-12-12 | Fișiere de context AI în `docs/ai/` + `CLAUDE.md` în rădăcină | Orice sesiune nouă de AI pornește cu aceleași reguli; `CLAUDE.md` e citit automat de Claude Code, `AGENTS.md` de Codex și alții. | Un singur fișier uriaș (greu de citit și de ținut la zi). |
| 2026-12-06 | `minSdk 24` (Android 7.0) | Cerut de Protecția automată Google Play; acoperă aproape toate telefoanele active. | `minSdk 22` (respins de Play). |
| 2026-12-06 | Versiunea din Google Play trimite actualizările native la magazin | Regulile Play interzic instalarea de APK-uri din afara magazinului. Pachetul web OTA rămâne permis. | APK descărcat din aplicație. |
| 2026-12-06 | Bara de jos originală, cu 3 butoane, culorile originale | Marius a respins bara reproiectată; utilizatorii cunosc deja bara. | Bara nouă din propunerea de redesign. |
| 2026-12-06 | Cheia de semnare OTA generată pe server și ținută în Vault; `ota-sign` semnează doar pentru workflow-ul de pe `main`, dovedit prin OIDC | Cheia nu există nicăieri în GitHub; nimeni din afara workflow-ului nu poate semna o actualizare. | Cheie privată ca secret GitHub. |
| 2026-12-06 | Copie zilnică a bazei, criptată, cu probă de restaurare | O copie care nu a fost restaurată niciodată nu e o copie. Planul gratuit Supabase nu are copii la cerere. | Doar copiile Supabase. |
| 2026-12-05 | Capacitor 7 pentru Android/iOS, cu versiuni fixate exact | Același cod web, fără rescriere; versiunile fixate sunt cele verificate pe telefon. | React Native / Flutter (rescriere completă); versiuni cu `^`. |
| 2026-12-05 | `@capgo/capacitor-updater` fixat la 7.53.0, pachetul servit din ramura `ota` prin `raw.githubusercontent.com`, cu SHA-256 | Pluginul cere amprenta; GitHub Releases face redirecționare, care strica descărcarea. | Descărcare din Releases. |
| 2026-12-05 | Notificări de la server prin Firebase (FCM) pe Android | Notificările locale nu ajung dacă aplicația a fost oprită de sistem. | Doar notificări locale. |
| 2026-12-05 | PIN uitat se resetează doar cu cod pe e-mail; încercările greșite cresc pauza | Înainte, PIN-ul se putea ocoli; acum doar proprietarul contului îl resetează. | Întrebare de siguranță. |
| 2026-12-05 | `supabase-js` din CDN cu `integrity` (SRI) și CSP | Dacă CDN-ul e compromis, browserul refuză scriptul modificat. | Fără SRI. |
| 2026-12-04 | Funcția `ai` cere acord explicit (`ca`) și plafoane pe server | GDPR și regulile magazinelor: date trimise la un serviciu AI din SUA doar cu acord; costul AI nu poate scăpa de sub control. | Apel direct din client cu cheia în cod. |
| 2026-11 | Cereri externe (locuri, vreme) prin server, cu start/poll | Cheile și limitele stau pe server; aplicația nu se blochează cât așteaptă. | Apel direct din client. |
| 2026-11 | Familia criptată în client (PBKDF2 + AES-GCM) | Serverul nu trebuie să poată citi datele familiei; un furt al bazei nu expune nimic. | Criptare doar pe server. |
| 2026-11 | Starea locală e sursa de adevăr, serverul e copie | Aplicația merge fără internet și fără cont. | Aplicație doar online. |
| 2026-11 | JavaScript simplu în părți `q*.html`, extinse prin înveliș | Un singur fișier, fără pas de compilare, ușor de încărcat ca PWA; fiecare versiune adaugă o parte fără să rescrie cele vechi. | Framework (React/Vue), bundler. |
| 2026-11 | Supabase în Frankfurt | Date în UE (GDPR), plan gratuit generos, Auth + Postgres + funcții într-un loc. | Firebase (date în afara UE implicit), server propriu. |
| 2026-12-06 | Rulările lungi (teste complete, build-uri) pe calculatorul lui Marius; după 2 minute fără răspuns, în cloud | Mai rapid și gratuit; cloud-ul rămâne plasă de siguranță. | Mereu în cloud. |
