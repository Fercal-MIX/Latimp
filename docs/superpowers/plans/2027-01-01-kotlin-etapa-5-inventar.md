# LaTimp Kotlin stage 5: inventory for "Timp liber" and "Din poză"

> **Checked on the live panel, 1 January 2027 (read only), overrides the assumptions below:** `mon.free=true`, control, sparks, invites, referrals off; AI off; `flags={fcm:true}`; no `f`. `content`: 120 `fallback_ideas` (lines `categorie | titlu | text | cost`), empty `try_lists`, empty `challenge`, no `rules`. `plans.features` has tier **off** for: `attachments`, `cat_extra`, `family`, `family_gifts`, `people`, `gift_ideas`, `ideas`, `try_lists`, `reminders_extra`, `widget`, `year_review`, `photo_read`, `car_km`, `price_history`, `still_using`. In Timp liber only `gift_ideas` is enforced by the site (q7a:57 forces `flags.gifts=false`), so **the Cadouri segment is hidden today**; `ideas`, `people`, `try_lists`, `weekend`, `challenge`, `holidays`, `polls` are never checked there.
> The SQL of `wx_*`, `near_*` and the vote functions was read too: shapes as in section 5; statuses are `ok|wait|busy|fail|none|bad`, and the place fallback always returns empty `w` and `o`.

Base: branch head `d73c7a4`, site `VER` 1.41. File names without a path are in `src/parts/`. "W" = where the WINNING definition is; wrappers are listed in the order they apply (build order in `src/build.sh`: ... q4a1 q4a2 q4b q4c ... q5e ... q7a q7c q7f ... q7y q7z q8a-q8h q8j q8i q8k q9n q6 q6d q9u q8l q9v q9w q9x q9y q9i).
"[run]" = seen by running the built web version (`build_web.sh` output, Playwright, `src/tests/fake_sb.js` as server, every outside request blocked or answered locally, no production call).

**What "today" means.** Config used: `mon:{free:true,control:false,sparks:false,...}`, `ai.on:false`, `flags:{fcm:true}`. The repo does not contain the live config: `mon.free=true` comes from plan 2d (line 34), sparks/control off from the user's own notes, AI off and flags from the task. The live `app_config.content` is NOT known here (fallback ideas, challenge, try lists, `rules.events`): read it once before planning, because it changes what users see (section 4).
Consequences: `accNow().source=="free"` (q7a:6), so `ideasFree()` is true (q4a1:26): no quota, no cost tags, no paywall; `can()` is true for everything not hidden in `plans.features` (q7a:19).

## 1. Screens, in order

### 1.0 Frame (`free`, q4a1:43; wrapped q7z:56 which ticks `S.fs.idea`; DOM rearranged by `navHarvest`, W q9v:35-62)
Header "Timp liber" / "Idei, cadouri și planuri". Pill "✦ N scântei" / "✦ Invitație" -> `openPlan('free')`: **hidden today** by `accPost` (q7a:131).
Segments visible today [run], in this order: **Idei · Lângă mine · Salvate[ N]**; under it, only on Idei/Cadouri, a second segment (`.fsub`, group label "Ce cauți"): **Pentru tine · Cadouri**.
- "Cadouri" missing if `CFG.flags.gifts===false` (also forced by `fHid("gift_ideas")`, q7a:57); then the sub-segment is not drawn at all. "Lângă mine" missing if `flags.near===false`. Both flags default true (`defCfg`, q2:71), so `{fcm:true}` leaves them on.
- Tapping the active bottom tab opens the menu "Timp liber" (`navMenuHtml`, W q8l:92-102): rows **Idei, Cadouri, Salvate, Lângă mine** (old order, different from the segment) with a tick on the active one.
- News card (`newsCard`, q5d:5 -> q8b:53 off when `nt.news===false` -> q8e:43 `payCard()` in front) sits between the segment and the content. Only when the panel has a live announcement; "payCard" is stage 6.

### 1.1 Idei ("Pentru tine") (`ideasView`: q4a1:50 -> q8d:40 -> q8f:65 (W)); verified order [run]
1. Hero: date (weekday, day, month), `dayTitle()` "Idei pentru dimineața asta / după-amiaza asta / seara asta" (<12, <18, else), "Alege situația și primești idei concrete."
2. Weather card (`wxCard`, q8f:54), not in "Ce spun":
   - never answered: "Vremea automată" / "Ideile țin cont de vremea de azi de la tine. Folosim locația aproximativă (cam 10 km), doar pentru prognoză." [Pornește | while loading "Aflăm vremea…"] [Nu acum]. "Nu acum" or "Oprește" hides the card for good (`{no:1}`; there is no way back in the site).
   - on, no data: "Aflăm vremea…" or "Nu am putut afla vremea acum" / "Încearcă din nou peste puțin timp." [Încearcă din nou] [Oprește]
   - on: "Azi: 1…9°, ploaie" / "Acum 3°. Ideile țin cont de asta: „Ploaie”." or "Vremea pentru idei: „X”, din Ajustează." or "Vreme obișnuită, fără filtru." / "Date meteo: MET Norway · Oprește" (link https://www.met.no/en).
3. "Sugestii pentru tine": chips, `nowSug()` (1 or 2) + first 3 of `EXS` (the 4th, "Cu prietenii, fără să cheltuim", is never shown).
4. "Categorie": Acasă, Afară, Cu cineva, Pentru mine, Ce spun. "Situația": 4 chips of the category.
5. Collapsible "Ajustează[ · n]" (not in Ce spun): Cu cine (Singur, În doi, Cu copiii, Cu prietenii, Familie), Cât timp (1 oră, O seară, O zi, Weekend), Vremea (Senin, Ploaie, Frig, Cald), Energie (Liniștit, Activ), select Buget (Orice buget, Gratis, Sub 50 lei, Sub 150 lei). n counts FLT only, not the budget.
6. "Detalii (opțional)" max 200; placeholder "De exemplu: 2 copii de 4 și 7 ani, plouă" or, in Ce spun, "Despre cine e vorba, ce s-a întâmplat".
7. Paywall card (`paywall`, q4a1:31): hidden today. 
8. [Dă-mi idei] [Surprinde-mă]; line "Idei nelimitate în perioada de lansare."
9. After asking: "Idei · <situație>" (or "Formulări · ..."), idea cards as a horizontal poster carousel with dots when >=2 cards (`ideasCar`, q8k:53; 6 colours `PCOL`; the nav bar reflects the colour), then "Nu e ce cauți?" [Mai ieftin][Mai scurt][În casă][Vreme rea] (`refineBar`, q8d:33, not in Ce spun), then the note. With AI off and web: "Idei alese din lista LaTimp. Costurile sunt estimări. Verifică prețurile și programul."
   Idea card (`ideaCard`: q4a1:63 -> q8d:22 W): title, cost tag, text, derived tags (`ideaTags`), [Salvează/Salvată] [Pune în agendă] [Pe hartă, if `m`]. **Hidden while AI is off:** "Mai multe ca asta 1 ✦", "Plan pe ore 2 ✦" + the hour list, "Raportează", the "Generat cu AI" tag. In Ce spun only [Salvează].
10. Weekend card (`forYou`, q4c:33): "Weekendul tău, sâm., 2 ian. – dum., 3 ian." / "Nu ai nimic în agendă în weekend." or "Ai deja în agendă: sâmbătă: X; duminică: Y." / "Buget de ieșiri: cam N lei pe weekend." (when `bud.fun>0`) / "Cum e vremea?" 4 chips (same `FLT.wx`) / [Idei pentru weekend]; inside it, if a break starts within 45 days: "Minivacanță: <names>" / `breakLine` / "În zilele libere ai: ..." (`brNote`, q5e:97) [Idei pentru minivacanță] [Toate zilele libere], else [Zile libere și minivacanțe]; note "Prognoza automată vine cu aplicația instalată. Până atunci, alegi tu vremea." (stale, see 8).
11. Monthly challenge (`chCard`: q4c:46 -> q7c:27 W): off: "Provocare: ceva nou în fiecare lună" [Pornește] + text; on: "Provocarea lunii · Ianuarie", tag "încă nu"/"făcută", text or "Ai făcut: X.", "Serie: n luni la rând.", panel steps as bullets, [Am făcut-o | Schimbă] [Oprește provocarea].
12. "Evenimente reale" (`evCard`, q8d:38), **only when CAT is Afară or Cu cineva**: links Zile și Nopți, iabilet, Fever București, or the panel's `rules.events`. Drawn last, after the challenge.

Sheets: "Zile libere și minivacanțe" (`holShow`, q4c:27); "Ce ai făcut nou?" (`chDone`, q4c:52: field max 80, up to 6 saved ideas as chips, [Bifează luna] [Scoate bifa if done] [Renunță]); "Înainte de prima idee" (AI consent, `aiAsk`, q5g:4, wrapped q7y:39 so it is **not shown while AI is off** [run: `S.aiq` stays 0]).

### 1.2 Cadouri (`giftsView`, W q4a2:67), visible today
Hero "Cadouri / Ce cadou să iau? / Spune pentru cine și primești idei, cu căutări gata făcute."; "Persoane" chips + "+ Persoană" and, with one chosen, [Fișa lui X] (`pplChips`, q5e:32); "Încearcă un exemplu" (4, `GEX`); Pentru cine (6), Ocazie (5), Buget (4); Detalii max 200; [Dă-mi idei de cadouri] + same quota line.
Result, AI off: the 3 `GF` cards, always the same whatever is chosen: title, text, two rows "Caută: <expr>" [eMAG] [Google Shopping] tag "căutare", and [Salvează pentru X] when a person is chosen. With a panel affiliate template: one link `aff_n` or "Vezi oferta", tag "link afiliat". Closing note "Idei de bază: serviciul de idei nu a fost disponibil, ... Sunt căutări simple, fără afiliere. Prețurile le vezi în magazin: aplicația nu le inventează."
Person sheet (`pOpen`: q5e:12 -> q5i:20 W, duplicate-date warning): "Ce știi despre X" note max 200; Date importante [Adaugă o dată] [Idei de cadou]; Cadouri salvate, each [O iau eu/✓ O iau eu] [Arată familiei/✓ Văzut de familie, only with `S.fam`] [Am luat-o] [Scoate]; "În familie" (`famGiftsFor`: "o ia"/"propune"); "Ce i-ai luat" + add field max 80; [Închide] [Șterge persoana, only if no dates]. "Persoană nouă" sheet (`pNew`, q5e:30), name max 40.

### 1.3 Salvate (`savedView`, W q4c:151; the q4a1:70 version loses), visible today
[Caută] (`srOpen`); hero "Colecția ta / Idei salvate / N idei. Salvarea este gratuită."; saved cards [Pune în agendă] [Pe hartă] [Șterge] (+Raportează for `ai:1`); vote card (1.4); lists.
Lists (`listsView`: q4c:65 -> q7c:40 W): Filme, Cărți, Restaurante, Locuri, Altele with open counts; add field max 80; checkbox rows, ✕; done ones last (max 20); [Idei din lista mea] if any open; panel block "Propuneri pentru liste" ("+ Dune" chips, 12 per list, 6 lists) only with panel content.

### 1.4 Vote (`pollCard`: q4c:83 -> q8d:60 W)
No vote: "Alegeți împreună" [Pornește un vot] [Am un cod de vot]. Visible to all; **both need an account** at the next step [run: account sheet with "Ca să pornești un vot, ai nevoie de un cont..." / "Ca să votezi, ..."].
Active: "Planul votat cu prietenii", "N voturi", code XXXX-XXXX, options with counts, "Când" with counts, "Au votat: ..." [Pune câștigătorul în agendă, if votes] [Trimite linkul] [WhatsApp] [Copiază codul] [Închide votul].
Sheets: create (`pollNew` W q7f:11; first 12 saved ideas, first 2 ticked, 2-4 allowed, 5 `PTIMES`), enter code (`pollJoin` q4c:101 + `pollFind` W q7f:25), ballot (`pollBallot` q4c:113, `pollVote` W q7f:35). Needs 2 saved ideas: toast "Salvează cel puțin două idei, apoi pornește votul".

### 1.5 Lângă mine (`nearView`: q7y:170 -> q8g:54 W, skeleton while loading); q4a2:87 is dead on web
Hero; "Caută pe hartă lângă tine" (8 Google Maps searches `NMQ`, no permission needed); card "Lista locurilor din jur" + privacy text + [Folosește locația mea | "Caut în jur…"] + error line.
With results: category chips (only if >1 category), up to 40 rows "name / type, 650 m" [Hartă] [Site, if `w`] [Salvează], OSM credit link, [Caută din nou de aici] [Șterge rezultatele], then the Maps card. Location is asked only on tap.

### 1.6 Entry points outside the tab
- Agenda card, `per` with t in zi/onom/anv: [Idei de cadou] when 0<=left<=21 and `flags.gifts!==false` (q3c:125, `giftFor` q3c:146); [Fișa] when named (`personBtn`, q5e:39). Visible today; [Fișa] usually ends up in "⋯" (q9y:38 keeps only the first button).
- "Cum a fost?" [Grozav] [Așa și așa] on `per/ev` whose note starts "Ales la vot", 1-14 days after the date (q8d:73, `howWas` q8d:78).
- Agenda mini-vacation notice: `brLine` inside the alerts block, or card `brWarn` if there are no alerts (`alertsPlus`, q5h:28-29; the alerts block itself is moved out of the page into the top island by q9i:177), within 30 days and only if non-personal items fall in the break.
- Search groups Persoane, Idei salvate, Liste de încercat (q5f:50-55; `srGo` q5f:57).
- "Primii pași" step "Cere o idee de timp liber" (q7z:31, `fsIdea`); Year sheet numbers (q5f:81); budget card "Pentru ieșiri, pe lună" feeds 1.1 (q5e:42-48).

### 1.7 Season
No season setting. Only `nowSug()` by month/weekday/hour, and the holiday calendar.

## 2. State

| Key | Shape | Written by | Other users |
|---|---|---|---|
| `saved` | `[{t<=80,d<=260,c<=24,m<=50,ts:ms,ai?:1}]`, max 60, newest first, **no id** | `saveIdea` q4a2:50, `nearSave` q7y:163, `unsave` | year (`ts` in year), search, backup file (q5c:225), vote options, challenge chips |
| `tl` | `[{id,k:film\|carte\|rest\|loc\|alt,n<=80,dn}]`, max 300 | `tlAdd` q4c:71, `tlDone` W q5e:99, `tlDel`, `tlPick` q7c:44 | year (all `dn`, any year), search |
| `ch` | `null \| {on,m:{"YYYY-MM":{t<=80,d}}}`, max 60 months | `chSet`, `chSave` q4c:55, `tlDone` (ticks the month if on and empty) | year "lucruri noi" |
| `ppl` | `{normC(name):{n,note<=200,gifts:[{t,d<=160,ts,me?,sh?}] max 30,given:[{y,t}] max 30}}` | q5e:21-35 | family package `gc` (`famGifts`, q5e:37: `{p,t,me}` only, max 50), year "cadouri", search |
| `poll` | `null \| {c:8 chars,o:[2-4],t:[..],at}` | `pollMake`/`pollEnd` W q7f:17,24 | none |
| `bud` | `{inc,fun}` | `budSet` q5e:46 | read here through `budWk` = fun/4 |
| `aiq`,`aic`,`age16` | consent time in ms, 0 = none | `aiOk` q5g:8, `photoOk` q3b:89 | sent as `ca`; settings rows (stage 7) |
| `photos` | count of photo reads | `photoRead` q3b:101 | limit `FREE_PHOTOS=3` |
| `credits`,`used`,`day` | Scântei, free ideas used on `day` | `pay` q4a1:29 | untouched today; stage 6 |
| `fs.idea` | 1 | q7z:56 | Primii pași |
| `st.taps.*` | counters, only if `stats` | `tap(k)`: map, gift, giftfor, near_go, near_map, events, refine, wa, wx_on | usage stats |
| item `rt` 1/2; item `note` "Ales la vot · <time>" | | `howWas`; `pollToAgenda` q5e:56 | card |
| `int` | 1 | dead `nearInt` | none |

Not in `S`, so never synced: `localStorage latimp.wx` `{on:1,la,lo,d:{now:{tp},days:[{d,mn,mx,pr,wet,sy}] max 4},t}` or `{no:1}`; `latimp.near` `{at,items:[{n,c,la,lo,m,o,w}] max 150}`; `latimp.cnt` (panel content). Memory only, lost on restart: CAT, SIT, FLT, DET, BUD, IDEAS, GIFT, GL, FSEG, TLF.

Old shapes/migrations: none specific. `mig` (q2:60) only fills missing keys; code guards `tl` and `ppl` types (`Array.isArray`, object test in `pplAll`), not `saved`. The v1 import (q2:64) has no leisure keys.

Merge (`merge3` q7s:33 = `Sync.merge`): `tl` merges by id. `saved`, `ppl`, `ch`, `poll`, `bud` are whole-key "local change wins": two phones saving an idea offline lose one side's ideas; a gift note on one phone can erase another's. Same as the site; do not change the format. `near`/`wx` never leave the phone.

Kotlin today: `LtState.FRESH` has every key (State.kt:17); `Recap.year` reads ch/tl/saved/ppl.given (Recap.kt:58-63); `Family.payload`, `Family.left`, `Family.member` already send, untick and receive gifts (`Member.gifts` is kept but shown nowhere); `Money.budSet` writes `bud`; `Actions.Primary.GIFT` exists (Actions.kt:281); `ConfigCache` already downloads and stores `content`, exposing only `rules`. `LegacyImport.cachedObject` can read `latimp.wx` and `latimp.near` from the old app's dump, but nothing does.

## 3. Rules for `:core` with an oracle from the site

Extract with `grab`/`slice` in `android/tools/web-fixtures.mjs`, in build order so the wrappers stack. Clock fixed, `TZ=Europe/Bucharest`, `Math.random` seeded or injected.

| Rule | Site (W) | Inputs -> output | Dates / randomness / edge |
|---|---|---|---|
| Now suggestions | `nowSug` q4a1:34, `dayTitle` q4a1:33 | LocalDateTime -> first 2 of: Nov-Dec "Târguri și luminițe de iarnă"; Jun-Aug "Seară de vară afară"; weekend <14h "Excursie de o zi"; weekday >=17h "Seară liniștită acasă"; weekend >=17h "Ieșim cu prietenii"; always "Zece minute pentru mine" | hour matters; oracle over a grid of month x weekday x hour |
| Apply suggestion | `useSug` q4a1:75, `setCat`, `tg` (W q8f:66 clears `WXA`) | resets det, filters, budget | |
| Surprise | `surprise` q4a1:76 | random category among the first 4 (never "Ce spun") and situation; clears filters and det, **not the budget** | 2 randoms: inject `Random` |
| Local ideas | `fallback`: q4a2:21 -> q7c:33 (panel) -> q8d:46 (filters) W | (cat, budget, time, wx, panel list, shown titles, Random) -> 3 built-in or up to 6 panel ideas | panel branch: category or uncategorised; "Gratis" filter if >=3; drops already shown if >=3 remain; Fisher-Yates; cut to 6; THEN each filter applies only if >=2 remain. Note `askIdeas` empties `IDEAS` first, so the "already shown" rule is dead in practice |
| Panel idea line | `cntFb` q7c:20, `CNTK` | `"cat \| title \| text \| cost"` or object -> `{k,t<=80,d<=240,c<=24,m}` | diacritics removed from the category; a first field that is not a category is the title |
| Tags | `ideaWhere`, `ideaPrice`, `ideaDur`, `ideaTags` q8d:15-21 (`OUTW`, `INW`) | idea, category, wx -> tags | JS `\b` is ASCII-only, so words next to a diacritic (ștrand, mănăstire) match differently under Unicode-aware `\b`; JVM tests and Android's ICU regex may also disagree, so write the boundary explicitly with `[A-Za-z0-9_]` lookarounds |
| Refine | `refine` q8d:27, `BSTEP`, `TSTEP` | cheap/short/in/rain -> new budget, time, cat, sit, wx | "short" with no time -> "O zi" |
| Clean | `clip`, `cleanQ` q4a2:8-9, `cleanIdeas` q4a2:18 | | `\p{L}\p{N}`, max 50 |
| Save | `saveIdea` q4a2:50, `unsave`, `nearSave` | state -> state; match by title; max 60; idea toggles, place does not | new items first |
| To agenda | `toAgenda` q4a2:57 | idea -> draft `{g:per,t:ev,n<=60,d:today+7,rep:0,auto:false,note:""}` | opens the form, does not save |
| Gifts | `shopLinks` q4a2:63, `affTpl` q4a2:62 | expr, `f.aff`, `f.aff_n` -> links | eMAG `https://www.emag.ro/search/` + encodeURIComponent with %20->`+`; Google `https://www.google.com/search?tbm=shop&q=`; template needs https and `{q}`. Java `URLEncoder` is not `encodeURIComponent` |
| People | `pplAll`, `pGet`, `pDates`, `pGift`, `pGiftMe/Sh/Del/Buy`, `pGiven`, `pDel`, `pNewGo`, `gSaveFor` q5e:5-35; duplicate warning q5i:20 | state -> state/derived | key `normC(name)`; birthday people appear without being in `ppl`; caps 30/30; `given.y` = current year |
| Gift context | `giftFor` q3c:146, `pGift` q5e:23 | item/person -> occ, det<=200 | det = "Pentru Ana. <note> I-am mai luat: <last 3>." |
| Family gifts in | `famGiftsFor` q5e:38 | members, key | compare `normC(g.p)` |
| Weekend | `wkndDays` q4c:31, `wkndBusy` q4c:32 | on Sunday = yesterday and today | day text ro/en |
| Breaks | `breaks` q4c:12 (memo q5i:16), `isOff`, `breakLine`, `brItems`/`brNote` q5e:92-97, `brLine`/`brWarn` | today -> `{a,b,n,names,leave?,ln?,la?,lb?}` | `HOL` spans year-1..year+2, computed at page load. `AgendaView.holidays(year)` already exists (AgendaView.kt:75) with an oracle |
| Weekend/break ideas | `wkndIdeas` q4c:39 -> q8f:68 W, `brIdeas` q4c:40 | -> time, wx, det<=200, budget | |
| Budget | `budWk`, `budBucket` q5e:47-48 | fun/4 -> <50 "Sub 50 lei", <150 "Sub 150 lei", else "Orice buget" | |
| Challenge | `mKey`, `chStreak` q4c:45, `chSave` q4c:55, `chSet`; panel `cntCh` q7c:17 | month keys; streak counts back from this month, or last month if this one is empty | panel challenge only if `month==mKey()` |
| Lists | `tlAdd`, `tlDone` W q5e:99, `tlDel`, `tlIdeas` q4c:74, `cntTl` q7c:24, `tlPick` | | max 300; `uid()` random |
| Vote | `pCode`, code regex `^[A-HJ-NP-Z2-9]{8}$`, `pollWin` q5e:52, `pollToAgenda` q5e:56, `PDAY`, `voteURL`, `waURL` q8d:55-59 | votes -> winner, next date with that weekday (Saturday if no time) | tie: first option; note "Ales la vot · X" max 80 |
| How was it | `howWas` q8d:78 | show if note starts "Ales la vot" and left in -14..-1 and no `rt` | |
| Weather | `wxKind` q8f:25, `wxWord` q8f:22, `wxDay`, `wxSat`, `wxApply` q8f:33 | day -> filter | order: snow, or mx<8 and wet<2 -> Frig; wet>=2 or pr>=1 or rain/sleet/thunder -> Ploaie; mx>=27 -> Cald; clearsky/fair/partlycloudy -> Senin; else "" . [run] sleet -> Ploaie, though `wxWord` draws snow |
| Near | `phCat`/`ovpCat`, `phParse` q7y:128-136, `nearDist`, `nearList`, `kmTxt` q7y:123 | Photon JSON, rounded position -> items | within 4000 m, dedupe on a ~200 m grid, 12 per type (8 playgrounds); "Loc de joacă" when unnamed; 50 m steps, "2,2 km" |
| Search | `srRun` q5f:44 groups | people 8, saved 8, lists 8 | extend `AgendaView.search` |
| AI (later) | `ctx`, `ideaPrompt`, `partArr`, `parseJ`, `aiKind`, photo mapping | | see 5, 6 |

## 4. Content

**Built-in** (all in q4a1 unless noted): CATS 5x4 situations, FB 5x3 ideas, FW, BUDS, EXS 4, GW/GO/GB, GEX 4, GF 3 gifts x 2 searches, EVL0 (q8d:36), TLK (q4c:63), PTIMES (q4c:78), PDAY (q5e:51), NC/NC1/NMQ (q7y:120-122), PCOL (q8k:52). About **5.7 KB of JSON, 228 strings** [run]. The same three FB ideas serve every situation of a category.

**Generation.** Do what `actions-defaults.json` does (web-fixtures.mjs:470): write `android/core/src/main/resources/web/leisure.json`, one tree with ro and en side by side, en obtained by running the site's own `tr()` (q6:7) over `I18N.d` (q6d). CI already fails on drift (`android-native.yml:36`, `git diff --exit-code` on that folder). Let the script fail when a VISIBLE string has no translation. [run] the only ones without: AI phrases (3rd item of each situation, never shown), prices like "~30 lei", search expressions and map queries (must stay Romanian), names, and the texts that EXS/GEX put into Detalii.
Interface text stays in `strings.xml`. Store Romanian values in state and links, translate only on display (as the site does: a saved idea is Romanian in `S.saved` even in English [run]).

**Panel** (`app_config`, key `content`, edited in `admin_panel.html:682-748`): `challenge {month,title,text,steps[]}`, `fallback_ideas [string|object]`, `try_lists [{name,items[]}]`, `rules.events [[name,https url]]` (max 5, W `evL` q8d:37), `whatsnew`. Site: `cfgLoad` q7a:35 -> `cntLoad` q7c:16, cached in `latimp.cnt`; re-read on return after 5 minutes. Kotlin: already fetched and cached by `ConfigCache`, old cache imported; only needs to expose `content`. Also needed from `app`: `flags.gifts`, `flags.near`, `flags.photo` (default true), `f.aff`, `f.aff_n`. Panel text is Romanian only; treat as untrusted (cut lengths, https only).

## 5. Network

| What | Call | Sent | Limits / failure | Today |
|---|---|---|---|---|
| Weather | `POST /rest/v1/rpc/wx_start` then `wx_poll` `{p_lat,p_lon}`, poll every 1.5 s up to 12 times; `{status:"wait"\|"ok",data:{now:{tp},days:[{d,mn,mx,pr,wet,sy}]}}` | position rounded to 0.1° | 60/h per account, 30/h per IP; works without account; cache 1 h on phone and server; failure -> retry card | visible |
| Places | direct `GET https://photon.komoot.io/reverse?lat=44.44&lon=26.1&radius=4&limit=40&osm_tag=...` twice (`PHQ`), 10 s each, no key [run] | position rounded to 0.01°, plus the phone's IP | third party (komoot); on failure `rpc/near_start` + `near_poll` (14 x 1.5 s), 60/h, 30/h per IP; server cache 7 days per privacy text | visible |
| Maps | `https://www.google.com/maps/search/?api=1&query=` | opens another app | | visible |
| Shops, events, wa.me, met.no, OSM | plain links | the search expression only | | visible |
| Vote | `rpc/open_poll {p_options,p_times}` -> `{code}`; `find_poll {p_code}` -> `{options,times,mine}`; `vote_poll {p_code,p_opt,p_tm,p_name}` -> `{ok}` or `{err: invalid\|own\|rate}`; `GET poll_votes?select=opt,tm,name&poll_owner=eq.<uid>`, same on `poll_guest_votes`; `DELETE polls?owner=eq.<uid>` | idea titles, times, the name typed | account required; open 20/h, find 30/min, vote 30/min; votes re-read every 30 s only while Salvate is on screen | visible |
| Vote page | `src/site/vot.html?c=CODE` on github.io, `find_poll_guest`/`vote_poll_guest` with a random token on the voter's phone | | stays web; 20/min | visible |
| AI | `POST /functions/v1/ai` `{kind:status\|ideas\|plan\|gift\|photo,prompt<=4000,ca,image?,media?,stream?}` with the session token; `{text}` or a text stream; errors `{err: auth\|consent\|off\|cap\|user_cap\|upstream...}` | section 6 | caps from the panel through `ai_take_srv`; 45 s upstream timeout; provider key only on the server | off: `status` answers `{ready:false}` |

The SQL of `wx_*`, `near_*` and the vote functions is **not in the repo** (only their limits, `20261212_rate_limits.sql:15-36`): shapes above are read from the client code. Export the definitions before writing the fake server.
Kotlin gaps: `Supa` sends the anon key when signed out, so weather/places work without account; it cannot stream; `errorCode` reads `error_code/code/error`, the `ai` function answers `err`. Photon must use a separate plain client: `Supa.send` would attach the token.

**Privacy today (AI off): asking for ideas or gifts sends nothing** [run: no request leaves]. So children's ages in Detalii, person notes and weekend titles stay on the phone (notes sync only inside the account agenda). With AI on they go to the provider: Detalii, filters, person note and last gifts (`GIFT.det`), weekend titles (`DET`). Location never enters the agenda.
**New for Kotlin:** the manifest has no location permission. Neither does anything in `mobile/` (the old app's `android/` folder is generated, no plugin for it), so in the installed Capacitor app weather and the places list probably always answer "Ai refuzat accesul la locație" (inferred, not tested: check the permission list printed by `android.yml:117`). Adding `ACCESS_COARSE_LOCATION` therefore means updating the Play Data safety form. Use coarse only: 0.1° and 0.01° rounding is enough, and `LocationManagerCompat` is in `core-ktx`, no new library; but then "200 m" is false precision on the list (decision needed: show coarser distances, or sort only).

## 6. "Din poză"

- Button next to "Adaugă" in Agenda (q3a:92), shown only if `PH && CFG.flags.photo`; `PH` = signed in + AI ready + server lists image types (`aiApply` q7y:28). **Nobody sees it today.** With AI on it also stays when the agenda has items [run], while "Adaugă" goes away (q9y:27). It is not in the "+" menu.
- `photoStart` q3b:82: `fHid("photo_read")`; without the plan, 3 free (`S.photos`); first time the consent sheet "Acordul tău, o singură dată" [Sunt de acord și am peste 16 ani] -> `S.aic`, `S.age16`; then the warning sheet with the file field.
- `photoRead` q3b:91: shrink to 1600 px, JPEG .82; prompt asks for `{tip,nume,nr,data,pret,perioada}`; `aiWeb` sends base64, `kind:"photo"` (server: 100 to 2,000,000 chars, costs 2 units).
- Result opens the NEW form, never saves: itp/rca/rov -> auto with `rep` from `AT`; talon -> auto "alt"; everything else, including "alta", becomes a **subscription**. `fromPhoto:1` shows "Citit din poză / Verifică fiecare câmp înainte să salvezi..." (q3c). [run] RCA -> `{g:auto,t:rca,n:"B 12 ABC",d,rep:12,note:"Allianz",car:"new"}`; the price read is dropped for cars.
- Withdrawal: `setAic` in settings (stage 7). Kotlin reuse: `Picked.kt` already shrinks to 1600 px, upright, location removed; `Draft` + `EditSheet`; `FromTextNote` beside it for the note.

## 7. Reuse in `android/`

| Piece | Existing |
|---|---|
| Frame | `Shell.kt`: `Tab.FREE` is only a centred title; `tapTab` ignores a second tap on it; `NavMenu(tab, ...)` draws only the Agenda menu; `BackHandler` already returns to Agenda |
| Chips, fields, notes | `Pill`/`Pills`, `TextBox`, `Select`, `CheckRow`, `FieldLabel`, `NoteText` (EditFields.kt); `Seg` (Toolbar.kt) for both segments |
| Sheets, buttons | `SheetScaffold`, `LtSheet`, `SheetButton`; `Tiles`/`Figure` |
| Messages | `Shell.note`, `noteCount` -> `Island`; `TapGuard` for double taps |
| Links | `openLink(uri, url)` (CardActions.kt:87); `https` checks as in `officialLinks` |
| Share, copy | copy: `YearSheet.kt:65`, `FamilySheet.kt:196`. No outgoing `ACTION_SEND` exists yet |
| Draft to agenda | `sheet = JsonObject to false` in Shell, as `calAdd` and Inbox do |
| Card buttons | `Actions.Primary.GIFT` and `PERSON` already computed and tested; `Btn` and `cardButtons` need the two entries (CardActions.kt:24) |
| Search, year, budget | `AgendaView.search` + `SearchSheet` (groups marked as missing); `YearSheet` shows leisure tiles only when non-zero, to become permanent; `BudgetCard` already writes `bud.fun` |
| Family gifts | sending and receiving done in `Family.kt`; only the person sheet has to show `Member.gifts` and offer "Arată familiei" (`LocalInFamily`) |
| Holidays | `AgendaView.holidays`; names have English in the month view |
| Panel, server | `ConfigCache`, `Supa.rpc/rest/function`; `account.open(R.string.<why>)` for "need an account" (no automatic continuation after sign-in, the site has one) |
| Island | `brLine` is missing from the panel (Island.kt:337, planned there for stage 7; belongs here) |
| Notifications | none in this area: the challenge says "Fără notificări"; a vote result is not notified. `Scheduler` needs nothing except that ideas saved to the agenda are ordinary items |
| CI | `fake-supabase.mjs` has only `set_reminders` and `register_fcm` among RPCs; add wx, near, vote. Photon needs a fake address in the debug build |

Related behaviour tests (`src/tests`): t23, t29 (panel content), t24 (vote), t26 (AI), t35 (near), t39 (weather), t8, t27, t31 (photo); also t12, t14, t17.

## 8. Traps

**Dead or losing code:** `savedView` q4a1:70; `nearView`/`nearInt` q4a2:87-89; `tlDone` q4c:72; the `DB`-based vote functions q4c:80-122 (`pollSub`, `pollNew`, `pollMake`, `pollEnd`, `pollFind`, `pollVote` replaced in q7f; `pollJoin`, `pollBallot`, `pollCard`, `pollCopy` still live); `navHarvest` q8l:81; 4th `EXS`; `la`/`lb` of `breaks` are computed and never shown.

**Site bugs seen (fix or keep, to decide; all small):**
1. [run] `wkndIdeas` sets Saturday's weather, then the redraw calls `wxApply`, which puts today's back: Detalii says "Vremea: cald." while the filter is "Ploaie". Recommend: keep Saturday's.
2. [run] The holiday sheet lists about 3 years with no year shown ("Boboteaza" twice), and says "până la sfârșitul lui 2027" though it reaches 2029. Recommend: show the year, compute the end.
3. [run] "Prognoza automată vine cu aplicația instalată" is still shown, under the automatic weather card. Drop it.
4. [run] `giftFor` does not clear `GIFT.pk`: after choosing Ana, "Idei de cadou" on Ion offers "Salvează pentru Ana". Recommend: set the person of the card.
5. [run] Tags on saved ideas depend on the category chosen now in Idei ("Puzzle" becomes "afară"). Recommend: no category guess for saved ones.
6. [run] "Tren spre un oraș apropiat ... Fără cazare" gets the tag "weekend" (`ideaDur` finds "cazare").
7. [run] Local filters rarely change anything: with 3 ideas and the "at least 2 remain" rule, "Afară" + Gratis + Ploaie still returns all three, and "Mai ieftin" repeats the list. Copying is faithful; real variety comes from panel content.
8. Vote ballot note says anyone with the code sees name and vote (q4c:115); the create sheet and the privacy text say only the owner does. Use the latter.
9. Stage 6: with AI on in the free period, the hour plan charges anyway: `S.credits` becomes -2 [run] (q4a2:48 lacks `ideasFree()`).
10. Gift results ignore person, occasion and budget when AI is off; the texts suggest otherwise.
11. Weather permission text says "setările browserului": in the app, "setările telefonului", with a button to open them.
12. Ending a vote ignores a server failure: the vote disappears here but stays open on the link. Recommend: keep it and say so.
13. `pGet` adds an empty person to `S.ppl` just by opening the sheet.

**Browser-bound:** `navigator.geolocation`, `navigator.share`, `<details>`, scroll-snap carousel with the nav bar reflection (a `HorizontalPager` is enough; the reflection is decoration), `render()` rebuilding everything (typed text lives in globals `DET`, `GIFT.det`), onclick strings used as identity, `setInterval` for votes (use the screen lifecycle).

**Lifecycle in Kotlin:** filters, results, chosen person, open ballot and typed text must survive rotation and lock (`configChanges` covers rotation; hold them in a class like `FirstText`). Person notes and gifts are private: covered when locked. No leisure text in logs.

**Accessibility:** [run] 0 of 33 chips have `aria-pressed`: use `selected` semantics. Poster colour `#c96f4a` with `#f4f2ea` text is 3.2:1 (the other five pass: 4.9 to 8.2), below 4.5:1 for body text; darken it. The carousel needs an item count for TalkBack. Error lines are live regions. Touch targets 48 dp (site: 40-44 px). Large text: 82% wide cards with fixed 230 px minimum must grow.

**English** [run]: still Romanian on the site: "Idei alese din lista LaTimp. Costurile...", "Idei de bază: ... ", "Nimic notat încă. Ce bifezi cu ...". All toasts I checked have translations. Web AI prompts are always Romanian, even in English (the "write every text value in English" suffix at q2:94 is not applied to `aiWeb`) [run]. Panel texts have no English.

## 9. Proposed cut

Order follows what people see today. Each sub-stage ends with an emulator run like 4c.

**5a. Idei, Salvate, liste, provocare (no network).**
1. Content + rules: `leisure.json` from the site (ro+en), `Leisure.kt` (nowSug, fallback incl. panel lines, tags, refine, save, toAgenda, lists, challenge) + `leisure-cases.json`; `ConfigCache` exposes content and flags.
2. Idei screen: frame, segments, tab menu, hero, suggestions, categories, Ajustează, Detalii, results, refine, events card.
3. Salvate: saved, lists, panel proposals, challenge card and sheet; search groups (ideas, lists), year tiles; "Pune în agendă".
4. Emulator: ask, save, restart, list tick also ticks the month, panel content from the fake server.

**5b. Weekend și cadouri.**
1. Rules: breaks, weekend, budget bucket, people, gift context, shop links, family gifts + oracle.
2. Weekend card, holiday sheet, `brLine` in the island and `brWarn` in Agenda.
3. Cadouri + person sheets; "Idei de cadou" and "Fișa" on cards; people in search; family gifts.
4. Emulator: gift saved for Ana, shown to the family on a second account, link opened.

**5c. Vremea, Lângă mine, votul (network and location).**
1. Weather: coarse location, `wx_*`, cache outside the agenda, card, filter priority; import `latimp.wx` (opt-in and "Nu acum").
2. Lângă mine: Photon client, fallback RPC, parse, list, maps links.
3. Vote: create, share, results, code + ballot, winner to agenda, "Cum a fost?".
4. Emulator with location permission granted, denied and "approximate"; fake RPCs and fake Photon.
Needs first: the live SQL of the functions; the Data safety update before release.

**5d. AI (invisible today; can move after stage 6).** Ideas, gifts, more, hour plan, consent, report link, then "Din poză". It depends on stage 6 (credits, `gate`, `photo_read` limit) and on the server's `status`. Recommended: do it **with or after stage 6**, before AI is switched on. Leave in 5a-5b one function that returns ideas, so AI plugs in there; no placeholder UI.

**Waits for stage 6:** pill "✦ scântei", `quota`/`pay`/`paywall`/cost tags, `openPlan`, `gate`/`can`/`fHid` beyond the flags, FREE_ITEMS in `toAgenda`/`pollToAgenda`, `payCard`. In 5a show the line "Idei nelimitate în perioada de lansare." with a `shortcut:` note.
**Waits for stage 7:** AI consent rows, usage counters (`tap`), legal texts, the news card, "Primii pași" unless it is built there (`S.fs.idea` should be written from 5a).

**Can be dropped, with reason:** nav bar reflection and poster entrance cascade (decoration); `nearInt`/old near screen and `DB` vote code (dead on web); streaming of AI text (the site itself falls back to a whole answer); 4th example; old order of the tab menu (use the segment's order); note 8.3; Site link and opening hours in Lângă mine, if the Photon path is the only one (`w` and `o` are always empty there; only the server fallback could fill them, so check its data first).

## 10. Not checked
Live `app_config` (plans, content, `f`), server SQL, behaviour inside the real Capacitor app, real Photon/MET answers, Google/eMAG landing pages, TalkBack. Contrast is computed from the colours, not measured on screen.
