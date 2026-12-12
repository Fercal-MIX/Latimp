# BUGS — registrul greșelilor, regresiilor și „halucinațiilor”

Scrie aici orice problemă prinsă, mai ales cele făcute de AI: funcții inventate, pachete inexistente, „am testat” fără test, regresii pe cazuri-limită. Scopul: aceeași greșeală să nu se repete. Rândurile noi sus.

Tipuri: **H** = halucinație AI · **R** = regresie · **C** = caz-limită · **M** = mediu/build · **S** = securitate

| Data | Tip | Ce s-a întâmplat | Cauza | Reparația / commit | Lecția (regulă nouă) |
|---|---|---|---|---|---|
| 2026-12-12 | M | `src/tests/runt.sh` intră într-un dosar temporar fix al unei sesiuni vechi (`/tmp/claude-0/…/scratchpad`). | Scriptul a fost scris într-o sesiune AI și copiat cu calea ei. | Deschis: de înlocuit cu dosarul scriptului. | Nicio cale absolută de sesiune în scripturi. |
| 2026-12-06 | R | Insula rămânea sub bara de stare pe Android; ecranul de pornire nu mergea pe WebView vechi. | Lipsea spațiul pentru bara de stare; CSS prea nou pentru WebView vechi. | `8d6ccf4` | Testează și pe Android 7 (minSdk 24). |
| 2026-12-06 | R | Focusul nu revenea pe buton după redesenarea paginii. | `render()` refăcea elementele, focusul se pierdea. | `193c12b` | După `render()`, focusul se pune înapoi explicit. |
| 2026-12-06 | R | Fundalul rămânea deschis după „Eveniment de viață” și „Din mesaj”. | Foaia nouă nu chema `closeSheet()`. | `0c3a9d6` | Orice foaie nouă se închide prin `closeSheet()`. |
| 2026-12-06 | M | Google Play a respins pachetul (minSdk prea mic). | Cerința Protecției automate Play. | `dcc9515` | Verifică cerințele Play înainte de încărcare. |
| 2026-12-05 | M | Actualizarea din aplicație nu se despacheta pe Android. | Arhiva avea câmpuri extra pe care Java nu le citește; descărcarea din Releases trecea prin redirecționare; pluginul cerea SHA-256. | `846f876`, `f984215`, `d9cf4d9` | Pachetul OTA: `zipfile` simplu, servit din ramura `ota`, cu amprentă. |
| 2026-12-05 | S | PIN-ul se putea ocoli; încercările nu erau limitate. | Resetare fără verificare de identitate. | `0b00bbc`, `30bbbf2` | Resetare doar cu cod pe e-mail; pauze crescătoare. |

## Cum scrii un rând bun
- **Ce s-a întâmplat:** ce a văzut utilizatorul sau testul, nu ce credea AI-ul.
- **Cauza:** cauza reală, găsită, nu presupusă.
- **Lecția:** dacă duce la o regulă, adaug-o și în `CONSTRAINTS.md` sau `CHECKLIST.md`.
