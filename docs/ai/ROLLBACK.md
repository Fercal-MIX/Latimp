# ROLLBACK — rețete sigure când ceva a mers prost

Regula de aur: **pe `main` nu rescrii istoria.** Anulezi cu un commit nou (`git revert`), care se poate și el anula. `reset --hard` doar pe ramura ta, nepublicată.

Înainte de orice schimbare mare făcută de AI, pune un semn de carte:
```bash
git tag inainte-de-<nume> && git push origin inainte-de-<nume>
```

## 1. Schimbarea nu e încă în commit
```bash
git status                     # vezi ce s-a schimbat
git restore src/parts/q3a.html # aruncă schimbările dintr-un fișier
git restore .                  # aruncă tot (atenție: ireversibil pentru fișierele nesalvate)
git clean -nd                  # vezi fișierele noi; apoi -fd ca să le ștergi
```

## 2. Commit greșit pe ramura ta (nepublicată)
```bash
git reset --soft HEAD~1   # anulează commitul, păstrează schimbările
git reset --hard HEAD~1   # anulează commitul și schimbările
```

## 3. Commit greșit deja pe `main`
```bash
git revert <hash>               # un commit
git revert <cel-mai-vechi>^..<cel-mai-nou>   # mai multe, în ordine
git push origin main
```
Pushul pe `main` reconstruiește aplicația Android și pachetul OTA, deci telefoanele primesc versiunea reparată.

## 4. Un refactor mare a stricat totul
```bash
git switch -c salvare-refactor        # păstrezi munca, pentru orice eventualitate
git switch main
git revert --no-commit <primul>^..<ultimul>
bash src/build.sh && bash src/build_web.sh   # verifici că versiunea veche se construiește
git commit -m "Revenire la versiunea dinainte de <refactor>"
```
Sau, dacă ai pus semn de carte: `git diff inainte-de-<nume> --stat` ca să vezi tot ce s-a schimbat.

## 5. Un singur fișier înapoi la o versiune bună
```bash
git log --oneline -- src/parts/q5c.html
git restore --source <hash-bun> src/parts/q5c.html
```

## 6. Actualizarea OTA a ajuns stricată pe telefoane
1. `git revert` pe `main` (rețeta 3) → workflow-ul publică un pachet nou, cu număr de versiune mai mare.
2. Pluginul de actualizare revine singur la pachetul anterior dacă cel nou nu pornește (notifyAppReady). Verifică în jurnalul workflow-ului că `ota-latest` s-a actualizat.

## 7. Baza de date
- O migrare greșită: scrii o migrare **nouă** care o anulează. Nu edita fișierul vechi.
- Date pierdute: copia zilnică criptată din `backup.yml` (artefactul workflow-ului). Restaurezi întâi într-un proiect de test, verifici, apoi în cel real.
- Funcțiile de pe server: redeploy cu versiunea anterioară din `src/supabase/functions/` (`git restore --source <hash> …`, apoi deploy).

## 8. Panoul de administrare (setări greșite)
Panoul are seturi de configurare salvate (`preset_save` / `preset_apply` prin `admin_call`): aplică setul anterior. Salvează un set înainte de o schimbare mare.
