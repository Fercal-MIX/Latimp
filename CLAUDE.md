# LaTimp — instrucțiuni pentru asistenții AI

Citește întâi, în ordine: `docs/ai/HANDOVER.md` (unde am rămas), `docs/ai/CONSTRAINTS.md` (ce nu se atinge), `docs/ai/MENTAL-MODEL.md` (cum gândește aplicația). Restul fișierelor din `docs/ai/` le deschizi când ai nevoie de ele.

## Ce este
Agendă de termene, bani și timp liber pentru România. Un singur cod web (PWA) care rulează și ca aplicație Android prin Capacitor. Server: Supabase (Frankfurt). Detalii: `docs/ai/ARCHITECTURE.md`.

## Reguli de lucru
1. **O singură funcție pe cerere.** Ia un singur rând din `docs/ai/ROADMAP.md`. Dacă cererea cere mai mult, spune ce lași pe dinafară.
2. **Codul se schimbă doar în `src/parts/`.** Fișierele din rădăcină (`index.html`, `sw.js`, `i18n-en.js`, `admin.html`, paginile legale) sunt rezultatul build-ului; nu le edita de mână.
3. **Build, teste, abia apoi publicare:** `bash src/build.sh` → `bash src/build_web.sh` → testele din `src/tests` → copiezi `src/web/{index.html,manifest.webmanifest,sw.js}` în rădăcină. Lista completă: `docs/ai/CHECKLIST.md`.
4. **Fără dependențe noi** în afara listei din `docs/ai/DEPENDENCIES.md`. Nu instala nimic „ca să încerci”.
5. **Graful de cunoștințe:** înainte de o schimbare, caută funcțiile atinse în graful proiectului (graphify) și verifică vecinii lor; după schimbare, actualizează graful.
6. **Fiecare schimbare aprobată** primește un rând în `docs/ai/DIFFS.md`; fiecare greșeală prinsă (inclusiv o „halucinație” AI) un rând în `docs/ai/BUGS.md`; fiecare alegere de bibliotecă sau tipar un rând în `docs/ai/DECISIONS.md`.
7. **Scrie modelul** cu care ai lucrat în `docs/ai/MODELS.md`.
8. **Nicio cheie secretă în depozit.** Depozitul e public. Ce secrete există și unde stau: `docs/ai/ENV.template.md`.
9. **Testele de securitate (pentest)** nu se rulează niciodată pe site-ul public sau pe proiectul Supabase real; doar pe o copie locală cu un proiect Supabase de test, și doar cu acordul scris al lui Marius.

## Convenții
- **Limba:** interfața și comentariile în română, cu diacritice. Textele noi din interfață primesc traducere în dicționarul englez (`src/parts/q6d.html`, `I18N.d`).
- **Stil:** JavaScript simplu, fără framework, fără pas de compilare (în afară de minificarea cu esbuild din `min_web.py`). Funcțiile globale existente se refolosesc: `render()`, `save()`, `toast()`, `openSheet()` / `closeSheet()`, `can()` pentru limitele planului.
- **Extinderi:** părțile noi extind funcțiile vechi prin „înveliș” (`const old=f; f=function(){...old()...}`). Ordinea din `build.sh` contează: nu muta părți.
- **Aspect (plan gratuit):** fundal `#eff1f2`; Agendă `#2c3a4a`/`#465b72`; Timp liber `#7a4c00`/`#9a6300`; Mai mult `#23272d`; font Plus Jakarta Sans. Bara de jos rămâne cea originală cu 3 butoane; mișcare lină și discretă.
- **Accesibilitate:** foile de jos (`openSheet`) păstrează focusul și se închid cu Escape; ținte de atingere de cel puțin 44 px.
- **Funcții complexe, dar ușor de folosit:** orice funcție nouă trebuie să se poată folosi fără explicații; opțiunile avansate stau ascunse până când sunt cerute.
- **Mesajele de commit:** în română, la timpul prezent, spun ce vede utilizatorul („1.34: …”).
