# MENTAL-MODEL — cum funcționează LaTimp, pe înțelesul tău

Dacă uiți tot restul, ține minte aceste zece lucruri.

1. **Aplicația trăiește în telefon.** Tot ce scrii (termene, bani, idei) se salvează întâi în telefon sau în browser. Serverul e doar o copie, ca să ai aceleași date pe mai multe dispozitive. Fără cont, aplicația merge complet, doar că nu se sincronizează.

2. **Un singur cod, trei locuri.** Același fișier `index.html` e site-ul, aplicația instalată din browser și, împachetat cu Capacitor, aplicația Android. Când repari ceva, repari peste tot deodată.

3. **Codul e împărțit în bucăți numerotate** (`src/parts/q1` … `q9x`). Un script le lipește în ordine într-un singur fișier. Bucățile noi „îmbracă” funcțiile vechi ca să le adauge ceva, de aceea ordinea contează.

4. **Patru funcții țin totul:** `save()` (salvează), `render()` (redesenează ecranul), `toast()` (mesajul scurt de jos), `openSheet()`/`closeSheet()` (foile care urcă de jos). Aproape orice funcție nouă le folosește.

5. **Ce ai voie să folosești o decide serverul.** Planul tău (gratuit, probă, plătit) vine de la Supabase prin `get_my_access`. În aplicație, `can("ceva")` răspunde da sau nu.

6. **Memento-urile au două drumuri.** Pe telefon, aplicația programează notificări locale. Pentru siguranță, serverul verifică la fiecare 5 minute ce memento-uri au ajuns la oră și le trimite prin push (web sau Firebase) sau e-mail.

7. **AI-ul e un ajutor, nu o cerință.** Ideile, cadourile și citirea din poză merg prin funcția `ai` de pe server, care are cheia. Fără acordul tău, fără cheie sau peste plafon, aplicația folosește ideile ei locale.

8. **Familia e criptată.** Datele comune ale familiei pleacă de pe telefon deja încuiate cu codul familiei. Serverul le păstrează, dar nu le poate citi. Dacă pierzi codul, nici noi nu le putem recupera.

9. **Actualizările ajung singure.** Când publici pe `main`, GitHub construiește aplicația Android și un pachet web semnat. Telefoanele îl descarcă, verifică semnătura și îl instalează.

10. **Panoul de administrare e telecomanda.** Din `admin.html` pornești sau oprești AI-ul, schimbi prețuri, planuri și texte, vezi erori și utilizatori. Toate setările stau în tabela `app_config`.

## Unde cauți când ceva nu merge
| Simptom | Primul loc |
|---|---|
| Ecran gol, nimic nu răspunde | Consola browserului; ultima parte schimbată din `src/parts/` |
| Memento care nu vine | Ecranul Notificări din aplicație; jurnalul funcției `send-reminders` în Supabase |
| AI nu răspunde | Panoul → AI (pornit? plafon?); secretul `AI_API_KEY` |
| Date care nu se sincronizează | Contul conectat? tabela `user_state` |
| Aplicația Android nu s-a actualizat | GitHub Actions → `android.yml`; versiunea `ota-latest` |
