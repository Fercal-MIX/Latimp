// Generează fișierele-oracol din codul real al site-ului (src/parts/q2.html, q3a.html, q4b.html). Nu edita ieșirea de mână.
import { readFileSync, writeFileSync, mkdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..", "..");
const out = join(root, "android/core/src/test/resources/web");
const src = readFileSync(join(root, "src/parts/q2.html"), "utf8");
const pick = (re, what) => { const m = src.match(re); if (!m) throw new Error(`nu găsesc ${what} în q2.html`); return m[0]; };
const freshSrc = pick(/const fresh=.*;$/m, "fresh");
// Versiunea 1.42 (agenda fără exemple, `firstRem`) e pe ramura `primul-termen`: din site dacă a ajuns acolo; altfel din copia ei, dar numai cât site-ul are încă textul din 1.41 ([old]).
// Copia stă în depozit fiindcă în CI ramura nu e descărcată.
const v142 = readFileSync(join(root, "android/tools/primul-termen.html"), "utf8");
const from142 = (site, re, old, what) => { const m = site.match(re) ?? (site.includes(old) ? v142.match(re) : null); if (!m) throw new Error(`${what}: site-ul nu mai are textul din 1.41, iar cel nou nu se poate citi`); return m[0]; };
const migSrc = from142(src, /^function mig\(o\)\{[\s\S]*?x\.ex\)\);return s\}$/m, 's.ui=Object.assign(b.ui,o.ui&&typeof o.ui=="object"?o.ui:{});return s}', "mig");
const { fresh, mig } = new Function(`${freshSrc}\n${migSrc}\nreturn {fresh,mig}`)();

const inputs = [
  {}, { warn: 14 }, { nt: "x", ui: null },
  { nt: { d: 3 }, ui: { fs: "l" }, items: [{ id: "a", g: "sub", t: "sub", n: "Netflix" }] },
  { xyz: { k: [1, 2] }, lang: "en" },
  { warn: 0 }, { warn: "14" }, { nt: null, warn: 5 }, { warn: 5, nt: { h: "08:00" } }, { warn: "Infinity" },
  { items: [{ id: "a", ex: 1 }, { id: "b", n: "Ștrand", zz: [1] }, { id: "c", ex: 0 }, { id: "d", ex: "da" }, { id: "e", ex: false }, { id: "f", ex: true }, { id: "g", ex: "" }, { id: "h", ex: null }, { id: "i", ex: {} }, null, "x", 3] },
  { items: [{ id: "a", ex: 1 }] }, { items: "x" }, { items: null }, { items: { ex: 1 } },
];
mkdirSync(out, { recursive: true });
writeFileSync(join(out, "fresh.json"), JSON.stringify(fresh()));
writeFileSync(join(out, "mig-cases.json"), JSON.stringify(inputs.map((i) => ({ in: i, out: mig(structuredClone(i)) }))));

// Familia: aceleași apeluri subtle ca derive/encr din src/parts/q4b.html, dar cu IV fix 0..11.
const q4b = readFileSync(join(root, "src/parts/q4b.html"), "utf8");
const normSrc = q4b.match(/const normCode=.*;$/m)?.[0];
if (!normSrc) throw new Error("nu găsesc normCode în q4b.html");
const normCode = new Function(`${normSrc}\nreturn normCode`)();
const b64 = (u) => Buffer.from(u).toString("base64");
const subtle = globalThis.crypto.subtle, en = new TextEncoder();
const raw = "abcde-12345 ", code = normCode(raw);
const base = await subtle.importKey("raw", en.encode(code), "PBKDF2", false, ["deriveBits", "deriveKey"]);
const key = await subtle.deriveKey({ name: "PBKDF2", salt: en.encode("buzunar-fam-k1"), iterations: 120000, hash: "SHA-256" }, base, { name: "AES-GCM", length: 256 }, false, ["encrypt"]);
const hb = await subtle.deriveBits({ name: "PBKDF2", salt: en.encode("buzunar-fam-h1"), iterations: 120000, hash: "SHA-256" }, base, 256);
const h = [...new Uint8Array(hb)].map((x) => x.toString(16).padStart(2, "0")).join("");
const iv = Uint8Array.from({ length: 12 }, (_, i) => i);
const plain = JSON.stringify({ t: "ITP Dacia", n: "ă î ș ț" });
const enc = new Uint8Array(await subtle.encrypt({ name: "AES-GCM", iv }, key, en.encode(plain)));
const o = new Uint8Array(12 + enc.length); o.set(iv); o.set(enc, 12);
writeFileSync(join(out, "family.json"), JSON.stringify({ code, raw, h, iv: b64(iv), plain, ct: b64(o) }));

// Agenda: definițiile finale din ordinea de build a site-ului (q2, apoi q3a, apoi suprascrierile din q3c și q8a), cu ziua de azi fixată.
const q3a = readFileSync(join(root, "src/parts/q3a.html"), "utf8");
const q3c = readFileSync(join(root, "src/parts/q3c.html"), "utf8");
const q8a = readFileSync(join(root, "src/parts/q8a.html"), "utf8");
const grab = (text, re, what) => { const m = text.match(re); if (!m) throw new Error(`nu găsesc ${what}`); return m[0]; };
const dayMs = grab(src, /\bDAY=864e5/, "DAY in q2.html");
const q2Agenda = ["pd", "fmt", "addM", "mon", "okDate"].map((n) => grab(src, new RegExp(`^const ${n}=.*;$`, "m"), `${n} in q2.html`));
const lfc = grab(src, /^const LFC=.*;$/m, "LFC") + "\n" + grab(src, /^const left=.*;$/m, "left");
const q3aAgenda = [/^const TYN=.*;$/m, /^const AT=.*;$/m, /^const maxT=.*;$/m, /^const ttl=.*;$/m, /^const sev=.*;$/m, /^function roll\(\)\{.*\}$/m].map((re) => grab(q3a, re, String(re) + " in q3a.html"));
const q3cAgenda = [/^Object\.assign\(GN,.*\);$/m, /^const XT=\{[\s\S]*?\]\]\};$/m, /^Object\.values\(XT\).*;$/m, /^TYN\.onom=.*;$/m, /^const mT=.*;$/m, /^function stat\(x\)\{[\s\S]*?<\/span>`\}$/m].map((re) => grab(q3c, re, String(re) + " in q3c.html"));
const q8aTyn = grab(q8a, /^TYN\.idx=.*;$/m, "TYN in q8a.html");
// Insula vie (2c-6): `snzOn` (q9w), `urg` (q9i) și `urgent` (insigna filei, q3a). `Date.now()` e fixat, ca amânările să fie deterministe.
const q9wU = readFileSync(join(root, "src/parts/q9w.html"), "utf8"), q9i = readFileSync(join(root, "src/parts/q9i.html"), "utf8");
const urgSrc = [grab(q9wU, /^const snzOn=.*;$/m, "snzOn"), grab(q9i, /^ const urg=.*;$/m, "urg").trim(), grab(q3a, /^const urgent=.*;$/m, "urgent")].join("\n");
// Vederea (2c): `dia`/`GORD` (q3c), `holYear`/`HOL` (q4c), `calView` (q5e, fără „Ce urmează” din q8k: celulele zilelor sunt aceleași), `srRun` (q5f), `islNext`/`nxHtml` (q8k).
// DOM-ul e stubat: esc/nice/LOC/card sunt identități, fiindcă din HTML citim doar clasele și numărul de termene.
const q4c = readFileSync(join(root, "src/parts/q4c.html"), "utf8"), q5eV = readFileSync(join(root, "src/parts/q5e.html"), "utf8"), q5f = readFileSync(join(root, "src/parts/q5f.html"), "utf8"), q8kSrc = readFileSync(join(root, "src/parts/q8k.html"), "utf8");
const holSrc = grab(q4c, /^const HOL=.*$/m, "HOL");
const viewSrc = [grab(q3c, /^const dia=.*;$/m, "dia"), grab(q3c, /^const PAIDG=.*;$/m, "GORD"), grab(q4c, /^function easterOrth\(y\)\{.*\}$/m, "easterOrth"), grab(q4c, /^function holYear\(y\)\{[\s\S]*?\]\]\}$/m, "holYear"),
  grab(q5eV, /^function calView\(a\)\{[\s\S]*? return h\}$/m, "calView"), grab(q8kSrc, /^function islNext\(\)\{.*\}$/m, "islNext"), grab(q8kSrc, /^function nxHtml\(\)\{[\s\S]*?<\/div>`\}$/m, "nxHtml")].join("\n") + `
let CMO=0,CDAY="",HOL=[];const esc=s=>String(s),LOC=()=>"ro",nice=s=>s,card=()=>"";
function srItems(v){const q=dia(String(v||"").trim());if(q.length<2)return null;${grab(q5f, /^ const has=s=>.*;$/m, "has")}${grab(q5f, /^ const it=S\.items\.filter.*;$/m, "it").trim()}return it}
const view={setTD:v=>{TD=v},setHol:v=>{HOL=v},setCmo:v=>{CMO=v},calView,islNext,nxHtml,srItems,holYear,dia,GORD};`;
const TODAY = "2026-12-16";
// can() fără acces plătit: mT(x) cade pe maxT(), ca în aplicația fără memento personalizat.
const normCSrc = grab(q3a, /^const normC=.*;$/m, "normC"), findCarSrc = grab(q3a, /^const findCar=.*;$/m, "findCar");
const carsMigrateSrc = grab(q3a, /^function carsMigrate\(\)\{[\s\S]*?\n if\(ch&&S\.at\)save\(\)\}$/m, "carsMigrate");
// Banii (2d): `abCatOf`/`abMo`/`abData` (q8j, apoi învelitoarea q9v cu „Estimări”), `moneySum` (q9v), partea de date din `moneyCard` (q3c; `can("monthly_total")` e scos:
// utilizatorii văd cardurile Control sub lansarea gratuită), `budSet` (q5e), `fcData` (q8a) și `abPack` (q8j). Se evaluează în același `new Function` ca Agenda (aceleași TYN, ttl, td, addM).
const q8jM = readFileSync(join(root, "src/parts/q8j.html"), "utf8"), q9vM = readFileSync(join(root, "src/parts/q9v.html"), "utf8");
const mcI = q3c.indexOf("function moneyCard(){"), mcJ = q3c.indexOf(" return `<div class=\"card\"><strong>Pe lună", mcI);
if (mcI < 0 || mcJ < 0) throw new Error("nu găsesc moneyCard în q3c.html");
const mcRaw = q3c.slice(mcI, mcJ);
const mcData = mcRaw.replace("function moneyCard(){", "function moneyData(){").replace('if(!can("monthly_total"))return"";', "") + " return{ms,by,mb,tot,ch}}";
if (mcData.includes("can(")) throw new Error("moneyCard: can() rămas");
const moneySrc = ["const render=()=>{};", grab(q8jM, /^const ABC=\[[\s\S]*?\]\];$/m, "ABC"), grab(q8jM, /^const ABN=.*;$/m, "ABN"), grab(q8jM, /^const abCatOf=.*;$/m, "abCatOf"), grab(q8jM, /^const abMo=.*;$/m, "abMo"),
  grab(q8jM, /^function abData\(\)\{[\s\S]*?return l\}$/m, "abData q8j"), grab(q9vM, /^function moneySum\(\)\{[\s\S]*?est,t:sub\+fac\+est\}\}$/m, "moneySum"),
  grab(q8jM, /^const ABCOL=.*;$/m, "ABCOL"), grab(q9vM, /^ABC\.push\(.*$/m, "ABC.push q9v"), grab(q9vM, /^\{const abD=abData;[\s\S]*?\n return l\}\}$/m, "abData q9v"),
  grab(q8jM, /^function abPack\(rs,cx,cy,lim\)\{[\s\S]*?\n return p\}$/m, "abPack"), grab(q5eV, /^function budSet\(k,v\)\{.*\}$/m, "budSet"),
  grab(q8a, /^function fcData\(\)\{[\s\S]*?return\{M,tot,avg\}\}$/m, "fcData"), mcData].join("\n");
// Familia (4a): pachetul din `famPush` și citirea din `famPull` (q7f, varianta web), cadourile (q5e) și rândurile din `famCard` (q4b), cu textul necriptat în locul lui `encr`/`decr`.
const q7f = readFileSync(join(root, "src/parts/q7f.html"), "utf8"), q4a2 = readFileSync(join(root, "src/parts/q4a2.html"), "utf8");
const fcI = q4b.indexOf(" const rows=[];", q4b.indexOf("function famCard(){")), fcJ = q4b.indexOf(' return `<div class="card">', fcI);
if (fcI < 0 || fcJ < 0) throw new Error("nu găsesc rândurile din famCard în q4b.html");
const famSrc = [grab(q4a2, /^const clip=.*;$/m, "clip"), grab(q5eV, /^function famGifts\(\)\{.*\}$/m, "famGifts"),
  `async function famPlain(){const FH="",FKEY=0,encr=(k,o)=>JSON.stringify(o);\n${grab(q7f, /^ const it=S\.items.*;$/m, "pachetul din famPush")}\n${grab(q7f, /^ const b=await encr\(.*;$/m, "encr din famPush")}\nreturn b}`,
  `async function famRead(data){const SBU={id:"eu"},FKEY=0,decr=async(k,s)=>JSON.parse(s);\n${grab(q7f, /^  const out=\[\];for\(const r of data.*\}$/m, "citirea din famPull")}\nreturn out}`,
  `function famRows(FAMV){\n${q4b.slice(fcI, fcJ)}\nreturn rows}`].join("\n");
const ag = new Function(`let NOWMS=0;const Date=class extends globalThis.Date{static now(){return NOWMS}};let S,UC=0;const uid=()=>"u"+(++UC),save=()=>{};const ${dayMs};let TD=new Date(2026,11,16);const td=()=>new Date(TD);const can=()=>false;
${normCSrc}\n${findCarSrc}\n${carsMigrateSrc}
${q2Agenda.join("\n")}\n${lfc}\n${q3aAgenda.join("\n")}\n${q3cAgenda.join("\n")}\n${q8aTyn}\n${viewSrc}\n${urgSrc}
${moneySrc}\n${famSrc}\nreturn {famPlain,famRead,famRows,abCatOf,abMo,abData,moneySum,moneyData,fcData,abPack,budSet,setNow:v=>{NOWMS=v},urg,urgent,setS:v=>{S=v;UC=0},get S(){return S},roll,carsMigrate,maxT,sev,ttl,mon,okDate,left,stat,TYN,GN,...view}`)();
// stat() dă HTML: scot tipul (kind/verb/n) din textul lui.
const VERBS = ["se reînnoiește", "expiră", "scadentă", "de plătit", "programat", "are loc"];
const parseStat = (h) => { const t = h.replace(/<[^>]+>/g, ""); let m;
  if ((m = t.match(/^(a trecut de|expirat de|întârziat de) (\d+) zi/))) return { kind: { "a trecut de": "PASSED", "expirat de": "EXPIRED", "întârziat de": "OVERDUE" }[m[1]], n: -(-m[2]), verb: null };
  if ((m = t.match(/^(.+?) (azi|mâine|în (\d+) zile)$/)) && VERBS.includes(m[1])) return { kind: "SOON", n: m[2] == "azi" ? 0 : m[2] == "mâine" ? 1 : +m[3], verb: m[1] };
  if ((m = t.match(/^în (\d+) zile$/))) return { kind: "LATER", n: +m[1], verb: null };
  throw new Error("stat necunoscut: " + t); };
const agStates = [
  { items: [
    { id: "m31", g: "sub", t: "sub", n: "Lunar 31", c: "m", p: 10, d: "2026-01-31", ad: 31 },
    { id: "y23", g: "sub", t: "sub", n: "Anual", c: "y", p: 120, d: "2023-03-10" },
    { id: "au", g: "auto", t: "itp", n: "Dacia", auto: true, rep: 24, d: "2024-12-20" },
    { id: "ng", g: "auto", t: "rca", n: "Fara auto", rep: 12, d: "2026-12-01" },
    { id: "pe", g: "per", t: "zi", d: "2026-12-15" },
    { id: "e1", g: "sub", t: "sub", n: "Gol", p: 5, d: "" },
    { id: "e2", g: "sub", t: "sub", n: "Invalid", p: 5, d: "2026-02-30" },
    { id: "e3", g: "sub", t: "sub", n: "Fara data", p: 5 },
    { id: "xa", g: "auto", t: "xa", n: "Custom" },
    { id: "pn", g: "per", n: "Doctor", t: "prog", d: "2026-12-17" },
    { id: "ev", g: "per", t: "ev", n: "Concert", d: "2027-01-20" },
    { id: "ad", g: "sub", t: "sub", n: "Ad numeric", c: "m", p: 7, d: "2026-11-05", ad: "5" },
  ], nt: { d: 7 } },
  { items: [{ id: "a", g: "sub", t: "sub", n: "A", p: 1, d: "2026-12-17" }, { id: "b", g: "auto", t: "alt", d: "2026-12-16", auto: true, rep: 1 }], nt: { d: 1 } },
  { items: [{ id: "a", g: "sub", t: "sub", n: "A", p: 2, d: "2026-12-20" }, { id: "p", g: "per", t: "alt", d: "2026-12-30" }] },
  // grupurile din q3c: facturi, casă, sănătate, documente, taxe; onomastică/aniversare; `n:""` ca în fisPack
  { items: [
    { id: "f1", g: "fac", t: "cur", n: "Enel", p: 230, d: "2026-12-10" },
    { id: "f2", g: "fac", t: "xf", n: "Salubritate", p: 0, d: "2026-12-18" },
    { id: "f3", g: "fac", t: "gaz", n: "", p: 80, d: "2027-01-05" },
    { id: "c1", g: "casa", t: "cen", n: "Apartament", d: "2026-12-16" },
    { id: "c2", g: "casa", t: "xc", n: "", d: "2026-12-17" },
    { id: "s1", g: "san", t: "den", n: "Ana", d: "2026-12-12" },
    { id: "s2", g: "san", t: "vet", n: "Rex", d: "2027-03-01" },
    { id: "d1", g: "doc", t: "pas", n: "Ana", d: "2026-12-20" },
    { id: "d2", g: "doc", t: "ci", n: "", d: "2026-12-14" },
    { id: "t1", g: "fis", t: "imp", n: "", d: "2027-03-31", p: "150" },
    { id: "t2", g: "fis", t: "du", n: "", d: "2026-12-15" },
    { id: "t3", g: "fis", t: "imp2", n: "", d: "2026-12-23" },
    { id: "o1", g: "per", t: "onom", n: "Maria", d: "2026-12-16" },
    { id: "o2", g: "per", t: "anv", n: "", d: "2026-12-19" },
    { id: "r1", g: "auto", t: "cas", n: "Dacia", d: "2026-12-30" },
    { id: "r2", g: "casa", t: "rgz", d: "2026-12-17" },
  ], nt: { d: 7 } },
];
const agOut = agStates.map((st) => {
  ag.setS(structuredClone(st)); ag.roll(); const rolled = structuredClone(ag.S);
  const rows = rolled.items.map((x) => { const ok = ag.okDate(x.d); const n = ok ? ag.left(x.d) : null;
    return { id: x.id, left: n, sev: ok ? ag.sev(n) : "", title: ag.ttl(x) ?? "", monthly: x.g === "sub" ? ag.mon(x) : null, stat: ok ? parseStat(ag.stat(x)) : null }; });
  return { in: st, rolled, rows };
});
writeFileSync(join(out, "agenda-cases.json"), JSON.stringify({ today: TODAY, tyn: ag.TYN, gn: ag.GN, states: agOut }));

// Salvarea: lanțul final saveItem/editItem/grab/delItem, în ordinea de build (q3b, q3c, q8a, q8b, q8h, q8j, q8i). DOM-ul e fals:
// Utilizator GRATUIT (can()=false, fără chei Control), în afară de istoric și cost (`item_history`), deschise în aplicație tuturor; cu limitele FREE_ITEMS/FREE_CARS ocolite (le decide serverul, etapa 6) și gate() deschis.
// `$` știe doar „ov” (foaie închisă), comutatorul Special (f_sp) și categoria (f_cat); restul dă undefined, deci grab() nu schimbă nimic.
// Învelitoarele care schimbă obiectul salvat și rulează aici: q3c (regula de bază), q8a (cu/pa/tr/fr/dur/old/mu, cr, car.fr),
// q8j (cat), q8i (sp). Doar interfață (stubate): q8b (primeOpen/WEB), q8h (animația cardului, undoToast), q8i siF (zbor de card), q8l (praf).
const q3b = readFileSync(join(root, "src/parts/q3b.html"), "utf8"), q8b = readFileSync(join(root, "src/parts/q8b.html"), "utf8");
const q8h = readFileSync(join(root, "src/parts/q8h.html"), "utf8"), q8i = readFileSync(join(root, "src/parts/q8i.html"), "utf8"), q8j = readFileSync(join(root, "src/parts/q8j.html"), "utf8");
const slice = (t, a, b, what) => { const i = t.indexOf(a); if (i < 0) throw new Error(`nu găsesc începutul ${what}`); const j = b === null ? t.length : t.indexOf(b, i); if (j < 0) throw new Error(`nu găsesc sfârșitul ${what}`); return t.slice(i, j); };
const sliceIncl = (t, a, b, what) => slice(t, a, b, what) + b;
const q3cEdit = slice(q3c, "function editItem(id,rn){", "function setG(k){", "editItem q3c");
const q3cSetT = slice(q3c, "function setT(k){", "function xtForm(c){", "setT+grab q3c");
const q3cSave = slice(q3c, "function saveItem(ed){", "function fisPack(){", "saveItem q3c");
const q3bDel = slice(q3b, "function delItem(){", "function gcal(x){", "delItem q3b");
const q8aTypes = grab(q8a, /^if\(!XT\.fac\.some.*;$/m, "idx") + "\n" + grab(q8a, /^if\(!XT\.casa\.some.*;$/m, "rgz") + "\n" + grab(q8a, /^if\(!AT\.some.*;$/m, "cas");
const q3cIsOther = grab(q3c, /^const isOther=.*;$/m, "isOther"), q3cGord = grab(q3c, /^const PAIDG=.*;$/m, "PAIDG/GORD");
const w8a = slice(q8a, "{const gr1=grab;", "/* ---- legături oficiale", "q8a grab+saveItem") + "\n" + grab(q8a, /^\{const ei1=editItem;.*\}\}$/m, "q8a editItem");
const w8b = slice(q8b, "{const si2=saveItem;", "\nfunction primeOpen", "q8b saveItem");
const w8h = slice(q8h, 'if(typeof saveItem=="function"){const si0=saveItem;', "\n\n/* U2", "q8h saveItem") + "\n" + sliceIncl(q8h, 'if(typeof delItem=="function"){const d0=delItem;', "an.oncancel=go},230)}}", "q8h delItem");
const w8j = slice(q8j, "{const grC=grab;", "</script>", "q8j grab+saveItem");
const w8i = grab(q8i, /^const SPT=.*;$/m, "SPT") + "\n" + grab(q8i, /^const spOn=.*;$/m, "spOn") + "\n" + slice(q8i, "{const siS=saveItem;", "\n\n/* ---------- notificările din aplicație", "q8i saveItem");
const sv = new Function(`let S,cur={},FIL="all",UC=0,TOAST=null,UT=[],SVCALL=false;const WEB=false,chOn=()=>false,moOK=()=>false,mOK=()=>false,SPR={},anim=()=>null,setTimeout=()=>0;
const uid=()=>"u"+(++UC),save=()=>{},closeSheet=()=>{},render=()=>{},drawItem=()=>{},openPlan=()=>{},haptic=()=>{},swap=()=>{},toast=m=>{TOAST=m},gate=()=>false,can=k=>k=="item_history",fxCard=()=>{},undoToast=(m,f)=>{UT.push(f)};
const FREE_ITEMS=Infinity,FREE_CARS=Infinity,${dayMs};${grab(src, /^const plus=.*;$/m, "plus")}
const td=()=>new Date(2026,11,16);
const $=i=>i=="ov"?{classList:{contains:()=>false}}:i=="f_sp"&&cur&&cur.g!="sub"&&!cur.ex?{classList:{contains:()=>spOn(cur)}}:i=="f_cat"&&cur&&cur.g=="sub"?{value:cur.cat||""}:undefined;
${q2Agenda.join("\n")}\n${normCSrc}\n${findCarSrc}\n${carsMigrateSrc}\n${q3aAgenda.slice(0, 3).join("\n")}
${q3cAgenda.slice(0, 5).join("\n")}\n${q8aTypes}\n${q3cGord}\n${q3cIsOther}
${q3cEdit}\n${q3cSetT}\n${q3cSave}\n${q3bDel}
${w8a}\n${w8b}\n${w8h}\n${w8j}\n${w8i}
const ok = t => t === "Salvat" || t === "Adăugat în agendă";
const run = (state, c, ed) => { S = structuredClone(state); UC = 0; TOAST = null; cur = structuredClone(c);
  saveItem(ed); const err = ok(TOAST) ? null : TOAST; const out = JSON.parse(JSON.stringify(S)); return err === null ? { state: out } : { err } };
const draft = (g, t) => { S = fresh0(); cur = {}; FIL = g; editItem(); if (t && cur.t != t) setT(t); const r = JSON.parse(JSON.stringify(cur)); FIL = "all"; return r };
const fresh0 = () => ({ pro: true, items: [], cars: [], nt: {} });
const del = (state, id) => { S = structuredClone(state); UT = []; TOAST = null; cur = { ...S.items.find(i => i.id == id), del: 1 }; delItem(); const a = JSON.parse(JSON.stringify(S)); UT.forEach(f => f()); return { afterDelete: a, afterUndo: JSON.parse(JSON.stringify(S)) } };
const mig = state => { S = structuredClone(state); UC = 0; carsMigrate(); return JSON.parse(JSON.stringify(S)) };
return { run, draft, del, mig, GORD, XT, AT, PT, TYN };`)();

const car1 = { id: "k1", n: "B 123 ABC" };
const baseItems = () => [
  { id: "a1", g: "sub", t: "sub", e: "🎬", n: "Netflix", p: 40, c: "m", d: "2026-12-20", ad: 20, uc: "2026-01-01", cr: "2026-01-01" },
  { id: "a2", g: "sub", t: "sub", e: "🎧", n: "Spotify", p: 10, c: "m", d: "2026-12-22", ad: 22, att: [{ id: "x", n: "f.pdf" }], hist: [{ d: "2026-01-02", p: 9 }], snz: "2026-12-25", zz: { k: 1 }, ph: [{ d: "2026-06-01", p: 8 }], ex: 1, cat: "streaming", sp: true },
  { id: "a3", g: "auto", t: "itp", n: car1.n, car: "k1", d: "2027-03-01", rep: 24, note: "", sh: true, fr: "2026-01-01", kmi: 15000, rd: 3 },
  { id: "a4", g: "per", t: "zi", n: "Ana", d: "2027-01-10", rep: 12, auto: true, ad: 10, note: "x", sh: false, mu: true },
  { id: "a5", g: "fac", t: "cur", n: "Enel", d: "2026-12-30", rep: 1, auto: false, ad: 30, p: 230, note: "", sh: false },
];
const stBase = (o = {}) => ({ cars: [structuredClone(car1)], items: baseItems(), nt: { d: 7 }, stats: false, st: { adds: 0 }, ...o });
const sub = (o) => ({ g: "sub", t: "sub", e: "📦", n: "Cloud", p: "10", c: "m", d: "2026-12-20", rep: 0, note: "", ...o });
const autoD = (o) => ({ g: "auto", t: "itp", n: "", d: "2027-01-05", rep: 24, note: "", ...o });
const perD = (o) => ({ g: "per", t: "zi", n: "Maria", d: "2027-02-01", rep: 12, auto: true, note: "", ...o });
const xtD = (g, t, o) => ({ g, t, n: "", d: "2027-01-15", rep: 0, note: "", p: "", ...o });
const saves = [
  [stBase(), sub({ n: "Netflix", e: "🎬", p: "12,5" })],
  [stBase(), sub({ c: "y", p: "99.99", d: "2027-03-31" })],
  [stBase(), sub({ p: "abc" })], [stBase(), sub({ n: "   " })], [stBase(), sub({ p: "" })], [stBase(), sub({ p: "-5" })], [stBase(), sub({ p: 0 })], [stBase(), sub({ p: 7.5 })], [stBase(), sub({ p: "1e2x" })],
  [stBase(), sub({ n: "  " })], [stBase(), sub({ d: "" })], [stBase(), sub({ d: "2026-02-30" })], [stBase(), (({ d, ...r }) => r)(sub({}))], [stBase(), sub({ d: "2026-12-31" })],
  [stBase(), sub({ cu: "USD", pa: 10, p: 46.2, tr: "2026-12-30", cat: "streaming", mu: true })],
  [stBase(), sub({ cu: "RON", tr: "", mu: false, cat: "" })], [stBase(), sub({ tr: "2026-02-30" })], [stBase(), sub({ tr: "2026-02-30", d: "" })],
  [stBase({ stats: true }), sub({})],
  [stBase(), sub({ rd: "7", p: "5" })], [stBase(), sub({ rd: 400 })], [stBase(), sub({ rd: -3 })], [stBase(), sub({ rd: null })], [stBase(), sub({ rd: "abc" })],
  [stBase(), xtD("fac", "cur", { n: "Enel", p: "230,5" })], [stBase(), xtD("fac", "gaz", { p: "abc" })], [stBase(), xtD("fac", "net", { p: "12.345", rep: 6 })], [stBase(), xtD("fac", "xf", { n: "" })], [stBase(), xtD("fac", "xf", { n: "Salubritate", p: "0" })],
  [stBase(), xtD("fac", "tel", { n: "Digi", p: "-1" })],
  [stBase(), autoD({ car: "k1", t: "rca" })], [stBase(), autoD({ car: "new", n: "Logan" })], [stBase(), autoD({ car: "new", n: "" })], [stBase(), autoD({ car: "new", n: "b 123 abc" })], [stBase(), autoD({ car: "new", n: "B-123  ABC!" })],
  [stBase(), autoD({ n: "  Dacia  " })], [stBase(), autoD({ n: "x".repeat(40), car: "new" })], [stBase({ cars: [] }), autoD({ car: "new", n: "Ford" })], [stBase(), autoD({ car: "zzz", n: "Ghost" })], [stBase(), autoD({ car: "new", n: "***" })], [stBase(), autoD({ car: "new", n: "ȘTEFAN ț" }) ],
  [stBase(), autoD({ car: "k1", t: "ulei", kmi: "15000", kml: "12000" })], [stBase(), autoD({ car: "k1", t: "rev", kmi: "abc", kml: "" })], [stBase(), autoD({ car: "k1", t: "ulei", kmi: 100001, kml: "-5" })], [stBase(), autoD({ car: "k1", t: "rev", kmi: 15000.6, kml: 2000000 })], [stBase(), autoD({ car: "k1", t: "ulei", kmi: null, kml: null })],
  [stBase(), autoD({ car: "k1", t: "rca", p: "99.999", rd: "7" })], [stBase(), autoD({ car: "k1", t: "rca", p: "abc" })], [stBase(), autoD({ car: "k1", t: "rca", fr: "2026-06-01" })], [stBase(), autoD({ car: "k1", t: "rov", dur: "6", fr: "2026-02-30" })], [stBase(), autoD({ car: "k1", t: "xa", n: "Custom" })], [stBase(), autoD({ car: "k1", t: "alt", rep: 0, sh: true, note: " asigurător " })], [stBase(), autoD({ car: "k1", rep: "12" })],
  [stBase(), autoD({ car: "k1", fr: "2026-06-01" }), 1], [stBase({ cars: [{ id: "k1", n: "B 123 ABC", fr: "2020-01-01" }] }), autoD({ car: "k1", fr: "2026-06-01" })],
  [stBase(), perD({ n: "Ana" })], [stBase(), perD({ t: "prog", rep: 0, auto: false, n: "Dentist" })], [stBase(), perD({ t: "onom", n: "Maria" })], [stBase(), perD({ t: "anv", n: "Ion" })], [stBase(), perD({ t: "conc", rep: 0, auto: false, n: "Concert" })], [stBase(), perD({ t: "xa", rep: 0, n: "Altceva" })],
  [stBase(), perD({ n: "" })], [stBase(), perD({ t: "xa", n: "" })], [stBase(), perD({ sh: true })], [stBase(), perD({ sp: false })], [stBase(), perD({ t: "prog", rep: 0, auto: false, n: "Dentist", sp: true })], [stBase(), perD({ t: "prog", rep: 0, auto: false, n: "Dentist", sp: false })],
  [stBase(), perD({ t: "ev", rep: 0, auto: false, n: "Festival" })], [stBase(), autoD({ car: "k1", sp: true })],
  [stBase(), xtD("casa", "cen", { n: "Apartament", rep: 24 })], [stBase(), xtD("casa", "xc", { n: "" })], [stBase(), xtD("san", "den", { n: "Ana", rep: 6, sh: true })], [stBase(), xtD("san", "vet", { n: "Rex", rep: 12, p: "100" })],
  [stBase(), xtD("doc", "ci", { n: "Ana", old: true })], [stBase(), xtD("doc", "ci", { n: "", old: false })], [stBase(), xtD("doc", "pas", { n: "Ana", rep: 60, rd: 30 })], [stBase(), xtD("doc", "cb", { d: "" })], [stBase(), xtD("doc", "cb", { d: "2028-02-29" })],
  [stBase(), xtD("fis", "imp", { p: "150", rep: 12 })], [stBase(), xtD("fis", "du", { d: "2027-05-25", rep: 12 })], [stBase(), xtD("fis", "xt", { n: "" })],
  // editări
  [stBase(), { ...baseItems()[1], n: "Spotify Duo", p: "15,5" }, 1],
  [stBase(), { ...baseItems()[1], p: 10 }, 1], [stBase(), { ...baseItems()[1], p: "10" }, 1], [stBase(), { ...baseItems()[1], sp: false }, 1], [stBase(), { ...baseItems()[1], cat: "", mu: true, tr: "2026-12-30", cu: "EUR", pa: 3, p: 15 }, 1], [stBase(), { ...baseItems()[1], n: "" }, 1], [stBase(), { ...baseItems()[1], d: "" }, 1],
  [stBase(), { ...baseItems()[2], d: "2027-06-01", n: "altceva", rd: "5", kmi: 1 }, 1], [stBase(), { ...baseItems()[2], car: "new", n: "Logan" }, 1],
  [stBase(), { ...baseItems()[3], n: "Ana M" }, 1], [stBase(), { ...baseItems()[3], rep: 0, auto: false }, 1],
  [stBase(), { ...baseItems()[4], p: "250", d: "2027-01-30" }, 1],
  [stBase({ items: [{ ...baseItems()[0], p: "abc" }] }), { ...baseItems()[0], p: "40" }, 1], [stBase({ items: [{ ...baseItems()[0], p: null }] }), { ...baseItems()[0], p: "40" }, 1], [stBase({ items: [{ id: "a1", g: "sub", t: "sub", n: "N", c: "m", d: "2026-12-20" }] }), { id: "a1", g: "sub", t: "sub", n: "N", c: "m", d: "2026-12-20", p: "3" }, 1],
  [stBase({ items: [{ ...baseItems()[0], ph: Array.from({ length: 12 }, (_, i) => ({ d: "2025-01-0" + (i % 9 + 1), p: i })) }] }), { ...baseItems()[0], p: "41" }, 1],
  [stBase({ items: [{ ...baseItems()[0], ph: "xx" }] }), { ...baseItems()[0], p: "41" }, 1],
  [stBase({ items: [{ id: "q1", g: "per", t: "zi", n: "Ana", d: "2027-01-10", rep: 12, auto: true, ad: 10, ex: 1 }] }), { id: "q1", g: "per", t: "zi", n: "Ana", d: "2027-01-10", rep: 12, auto: true, ad: 10, ex: 1 }, 1],
];
const sdOut = saves.map(([state, c]) => ({ in: { state, cur: c }, out: sv.run(state, c, !!c.id) }));
const draftIn = [["sub", null], ["fac", null], ["auto", null], ["per", "zi"], ["all", null], ["casa", null], ["san", null], ["doc", null], ["fis", null], ["per", null], ["per", "prog"], ["per", "onom"], ["per", "anv"], ["per", "conc"], ["auto", "rov"], ["auto", "ulei"], ["auto", "alt"], ["fac", "gaz"], ["casa", "xc"], ["doc", "ci"], ["sub", "sub"], ["xyz", null], ["fis", "du"], ["fac", "idx"], ["casa", "rgz"], ["auto", "cas"]];
const dnOut = draftIn.map(([group, type]) => ({ in: { group, type }, out: sv.draft(group, type) }));
const migStates = [
  { items: [] }, { cars: [{ id: "k1", n: "B 123 ABC" }], items: [{ id: "a", g: "auto", t: "itp", n: "b123abc", d: "2027-01-01" }, { id: "b", g: "auto", t: "rca", n: "Dacia", d: "2027-01-01" }, { id: "c", g: "auto", t: "rca", n: "dacia!", d: "2027-01-01" }] },
  { cars: [{ id: "k1", n: "A" }], items: [{ id: "a", g: "auto", t: "itp", n: "A", car: "k1" }, { id: "b", g: "auto", t: "itp", n: "", car: "gone" }, { id: "c", g: "auto", t: "itp", n: "   " }, { id: "d", g: "sub", t: "sub", n: "Netflix" }, { id: "e", g: "auto", t: "itp", n: " Ford " }] },
  { cars: "x", items: [{ id: "a", g: "auto", t: "itp", n: "Z".repeat(40) }] }, { cars: [], items: [{ id: "a", g: "auto", t: "itp" }], at: 5 },
];
const cmOut = migStates.map((st) => ({ in: st, out: sv.mig(st) }));
const dupState = stBase(); dupState.items.splice(2, 0, { ...dupState.items[1], n: "Duplicat" });
const delStates = [[dupState, "a2"], [stBase(), "a2"], [stBase(), "a1"], [stBase(), "a5"], [stBase(), "nope"]];
const dlOut = delStates.filter(([, id]) => id !== "nope").map(([state, id]) => ({ in: { state, id }, ...sv.del(state, id) }));
writeFileSync(join(out, "save-cases.json"), JSON.stringify({ today: TODAY, tables: { gord: sv.GORD, xt: Object.fromEntries(Object.entries(sv.XT).map(([k, l]) => [k, l.map((a) => [a[0], a[2]])])), at: sv.AT, pt: sv.PT }, save: sdOut, draftNew: dnOut, carsMigrate: cmOut, remove: dlOut }));

// Acțiunile cardului (etapa 2b2): lanțul final renew (q3c + q8h, q8i, q9w), Smart Snooze (q9w), itpCalc și cursul valutar (q8a), regulile RL() și butonul principal al cardului.
// Mediu fals ca mai sus (utilizator GRATUIT), dar cu Date fixat: `new Date()` și `Date.now()` dau NOW, setat de fiecare caz, într-un fus orar fix (altfel `snz` ISO ar depinde de mașina care rulează scriptul).
process.env.TZ = "Europe/Bucharest";
const q5c = readFileSync(join(root, "src/parts/q5c.html"), "utf8"), q5e = readFileSync(join(root, "src/parts/q5e.html"), "utf8");
const q8d = readFileSync(join(root, "src/parts/q8d.html"), "utf8"), q9w = readFileSync(join(root, "src/parts/q9w.html"), "utf8");
const a8Rules = slice(q8a, "const RULES0={", "const MONL=", "RULES0/RL in q8a");
const a8Itp = slice(q8a, "function itpCalc(fr){", "function itpGo(){", "itpCalc in q8a");
const a8Eun = slice(q8a, "const EUN=", "function itpCalc(fr){", "EUN/carOf q8a") + "\n" + slice(q8a, "function itpGo(){", "/* ---- abonamente: perioadă", "itpGo..autoExtra q8a");
const t3Tip = slice(q3c, "const TIP={", "const mT=", "TIP q3c").replace("const TIP=", "let TIP=") + "\n" + grab(q3c, /^const opts=.*$/m, "opts") + "\n" + slice(q3c, "const ONOM=[", "const onomSel=", "ONOM q3c") + "\n" + grab(q3c, /^const nextOcc=.*$/m, "nextOcc") + "\n" + grab(q3c, /^function onomPick\(i\).*$/m, "onomPick");
const a8Tips = grab(q8a, /^\{const T=RL\(\)\.tips;.*\}$/m, "tips merge q8a");
const a8Fx = grab(q8a, /^const fxRate=.*;$/m, "fxRate") + "\n" + grab(q8a, /^function fxApply\(\).*$/m, "fxApply");
const a8Cards = slice(q8a, "{const cd1=card;card=function(x,allow){", "\n\n/* ---- memento-uri", "card q8a") + "\n" + grab(q8a, /^\{const cd2=card;.*\}$/m, "card cuAnulez q8a");
const c3Card = slice(q3c, "function card(x,allow){", "function renew(id){", "card q3c"), c3Renew = slice(q3c, "function renew(id){", "function emptyX(){", "renew q3c");
const c3Done = grab(q3c, /^const DONE=.*;$/m, "DONE");
const h8Renew = grab(q8h, /^if\(typeof renew=="function"\)\{const r0=renew;.*\}$/m, "renew q8h"), h8Peak = slice(q8h, "function peakCheck(){", "/* U9", "peakCheck q8h");
const i8Spot = grab(q8i, /^const spOn=.*;$/m, "spOn") + "\n" + grab(q8i, /^const SPT=.*;$/m, "SPT");
const i8Renew = sliceIncl(q8i, "{const rn=renew;renew=function(id){const x=S.items.find(i=>i.id==id);", "return rn.apply(this,arguments)}}", "renew q8i");
const i8Card = slice(q8i, "{const cd=card;card=function(x){let h=cd.apply(this,arguments);if(!spOn(x)", "function starBurst(", "card q8i");
const d8Card = slice(q8d, "{const cd4=card;", "function howWas(", "card q8d");
const w9Habit = slice(q9w, "function habit(){", "function snooze(id){", "habit+snzOpts q9w") + "\n" + slice(q9w, "function snzSet(", "/* termenul amânat", "snzSet q9w") + "\n" + grab(q9wU, /^const snzOn=.*;$/m, "snzOn");
const w9Guide = slice(q9w, "const GUIDE0={", "const guideOf=", "GUIDE0 q9w") + "\n" + grab(q9w, /^const guideOf=.*;$/m, "guideOf");
const a8Svc = slice(q8a, "const SVC=[", "const CXG=[0,", "SVC q8a") + "\n" + slice(q8a, "const CXG=[0,", "function svcPick(", "CXG q8a");
const j8Cat = slice(q8j, "const ABC=[", "const ABCOL=", "ABC q8j") + "\n" + grab(q9vM, /^ABC\.push\(\[.*?\]\);/m, "ABC.push q9v") + "\n" + grab(q8j, /^const abCatOf=.*;$/m, "abCatOf");
const w9Card = slice(q9w, "{const cd=card;card=function(x){let h=cd.apply(this,arguments);if(!x||x.ex)return h;", "/* ---------- Weekly Briefing", "card q9w");
const act = new Function(`const RealDate=globalThis.Date;let NOW=0;class FD extends RealDate{constructor(...a){if(a.length)super(...a);else super(NOW)}static now(){return NOW}}const Date=FD;
let S,CNT=null,FX=null,TOAST=null,EDIT=null,FIELDS={},cur=null,grab=()=>{},drawItem=()=>{},CFG={flags:{gifts:true}};const WEB=false,mOK=()=>false,moOK=()=>false,save=()=>{},render=()=>{},closeSheet=()=>{},flashCard=()=>{},fxCard=()=>{},soft=()=>{},toast=m=>{TOAST=m},editItem=id=>{EDIT=id},nice=s=>s,can=()=>false,
 STAR="",esc=s=>String(s==null?"":s),leaf=()=>"",phTag=()=>"",stepTag=()=>"",kmLine=()=>"",sugg=()=>"",ico=()=>"",money=n=>String(n),offLinks=()=>"",$=i=>FIELDS[i],setTimeout=()=>0,document={createElement:()=>({setAttribute(){},remove(){}}),body:{appendChild(){}}};
const ${dayMs};const td=()=>{const n=new Date();return new Date(n.getFullYear(),n.getMonth(),n.getDate())};
${q2Agenda.join("\n")}\n${lfc}\n${normCSrc}\n${findCarSrc}\n${carsMigrateSrc}\n${q3aAgenda.join("\n")}\n${q3cAgenda.join("\n")}\n${q8aTyn}\n${q8aTypes}
${grab(q5c, /^const HM=.*;$/m, "HM")}\n${grab(q5c, /^const ntH=.*;$/m, "ntH")}\n${grab(q5e, /^const PDT=.*;$/m, "PDT")}\n${grab(q5e, /^const pk=.*;$/m, "pk")}\n${grab(q5e, /^function personBtn\(x\).*$/m, "personBtn")}
${c3Done}\n${c3Card}\n${c3Renew}\n${a8Rules}\n${t3Tip}\nconst TIP0={...TIP};\n${a8Itp}\n${a8Eun}\n${a8Fx}\n${a8Cards}
${h8Peak}\n${h8Renew}\n${i8Spot}\n${i8Renew}\n${i8Card}\n${d8Card}\n${w9Habit}\n${w9Guide}\n${w9Card}\n${a8Svc}\n${j8Cat}
const j = v => JSON.parse(JSON.stringify(v));
const setNow = ms => { NOW = ms };
const renewRun = (state, id, nowMs) => { S = structuredClone(state); setNow(nowMs); TOAST = null; EDIT = null; renew(id);
  const kind = EDIT !== null ? "edit" : TOAST === "Gata, l-am scos din agendă" ? "removed" : /^Următorul termen: /.test(TOAST || "") ? "moved" : "noop";
  const x = S.items.find(i => i.id == id); return { kind, state: j(S), d: kind === "moved" ? x.d : null } };
const snzRun = (state, id, nowMs) => { S = structuredClone(state); setNow(nowMs); const x = S.items.find(i => i.id == id);
  return snzOpts(x).map(([d, t]) => { S = structuredClone(state); snzSet(id, +d, t); return { label: t, until: new RealDate(+d).toISOString(), after: j(S) } }) };
const itpRun = (fr, rules, nowMs) => { CNT = rules === null ? null : { rules }; setNow(nowMs); return itpCalc(fr) };
const itpGoRun = (state, c, fr, rules, nowMs) => { S = structuredClone(state); cur = structuredClone(c); CNT = rules === null ? null : { rules }; setNow(nowMs); TOAST = null; FIELDS = { f_fr: { value: fr } }; itpGo(); FIELDS = {}; return { cur: j(cur), cars: j(S.cars), toast: TOAST } };
const rovDurRun = (state, c, v, nowMs) => { S = structuredClone(state); cur = structuredClone(c); setNow(nowMs); rovDur(v); return { cur: j(cur) } };
const euSetRun = (state, c, v) => { S = structuredClone(state); cur = structuredClone(c); euSet(v); return { cur: j(cur), cars: j(S.cars) } };
const onomRun = (c, i, nowMs) => { cur = structuredClone(c); setNow(nowMs); onomPick(i); return { cur: j(cur) } };
const tipRun = rules => { CNT = rules === null ? null : { rules }; TIP = { ...TIP0 }; ${a8Tips}; return j(TIP) };
const autoRun = (state, c, rules) => { S = structuredClone(state); CNT = rules === null ? null : { rules }; const h = autoExtra(c), nt = h.match(/<div class="note">(.*?)<\\/div>/), fr = h.match(/id="f_fr" type="date" value="([^"]*)"/);
  const sel = id => { const m = h.match(new RegExp('id="' + id + '"[^>]*>(.*?)</select>')), o = m && m[1].match(/<option value="([^"]*)" selected>/); return o ? o[1] : null };
  return { dur: sel("f_dur"), eu: sel("f_eu"), note: c.t === "rov" && nt ? nt[1] : null, fr: fr ? fr[1] : null } };
const fxRun = (state, fx, rules, nowMs) => { S = structuredClone(state); FX = fx; CNT = rules === null ? null : { rules }; setNow(nowMs); const before = JSON.stringify(S.items); fxApply(); return { changed: JSON.stringify(S.items) !== before, state: j(S) } };
const rlRun = rules => { CNT = rules === null ? null : { rules }; return j(RL()) };
const rateRun = (cu, fx, rules) => { FX = fx; CNT = rules === null ? null : { rules }; return fxRate(cu) };
const KIND = { solve: "SOLVE", spDone: "CELEBRATE", giftFor: "GIFT", pOpen: "PERSON", snooze: "SNOOZE" }, DONEK = { "Gata": "DONE", "Am plătit": "PAID", "Am reînnoit": "RENEWED", "Am făcut": "MADE" };
// primul buton fără clasa „g” din .acts, ca în q9y (cardMore); dacă toate au „g”, primul
const primRun = (state, x, nowMs) => { S = structuredClone(state); setNow(nowMs); const h = card(x), j0 = h.lastIndexOf('<div class="acts">') + 18, e = h.indexOf("</div>", j0);
  const bt = [...h.slice(j0, e).matchAll(/<button( class="([^"]*)")? onclick="(\\w+)\\([^"]*\\)">([^<]*)<\\/button>/g)].map(m => ({ g: m[2] === "g", fn: m[3], label: m[4] }));
  const p = bt.find(b => !b.g) || bt[0]; return p.fn === "renew" ? DONEK[p.label] : p.fn === "editItem" ? (p.label === "Detalii" ? "DETAILS" : "EDIT") : KIND[p.fn] };
const guideTypes = Object.keys(GUIDE0).filter(k => GUIDE0[k].r || GUIDE0[k].s);
return { itpGoRun, rovDurRun, euSetRun, onomRun, tipRun, autoRun, TIP0, ONOM, EUN, renewRun, snzRun, itpRun, fxRun, rlRun, rateRun, primRun, RULES0, guideTypes, GUIDE0, SVC, CXG, ABC, abCatOf };`)();
const ms = (s) => new Date(s).getTime(); // „2026-12-16T10:00:00”, fără Z = ora locală din Europe/Bucharest
const NOW0 = "2026-12-16T10:00:00";
const car2 = { id: "k1", n: "B 123 ABC", km: 152000 };
const rst = (items, o = {}) => ({ cars: [structuredClone(car2), { id: "k0", n: "Fara km" }], items, nt: { d: 7, h: "09:00" }, ...o });
const hist25 = Array.from({ length: 25 }, (_, i) => ({ d: "2024-01-" + String(i + 1).padStart(2, "0"), p: i, km: null }));
const rItems = [
  { id: "f1", g: "fac", t: "cur", n: "Enel", p: 230, d: "2026-12-10", ad: 10, rep: 1 }, { id: "f2", g: "fac", t: "gaz", n: "", p: 0, d: "2026-03-31", ad: 31 },
  { id: "f3", g: "fac", t: "net", n: "Digi", p: "12,5", d: "2026-12-30" }, { id: "f4", g: "fac", t: "cur", p: "80", d: "2027-02-28", ad: "30", hist: hist25, ss: [{ n: "a", dn: true }, { n: "b" }] },
  { id: "a1", g: "auto", t: "itp", n: "B 123 ABC", car: "k1", d: "2027-03-01", rep: 24, p: 150, kmi: 15000, kml: 100000, ss: [{ n: "a", dn: true }, { n: "b", dn: false }] },
  { id: "a2", g: "auto", t: "rca", n: "B 123 ABC", car: "k1", d: "2026-11-30", rep: 12, hist: [{ d: "2025-11-30", p: 900, km: 140000 }] }, { id: "a3", g: "auto", t: "rev", car: "k0", d: "2026-12-16", rep: "6", kmi: 5000 },
  { id: "a4", g: "auto", t: "itp", car: "k1", d: "2027-01-31", rep: 1 }, { id: "a5", g: "auto", t: "alt", car: "zz", d: "2026-12-20", rep: 0 }, { id: "a6", g: "auto", t: "alt", d: "2026-12-20" },
  { id: "a7", g: "auto", t: "rca", car: "k1", d: "", rep: 12 }, { id: "a8", g: "auto", t: "rca", car: "k1", d: "2026-02-30", rep: 12 }, { id: "a9", g: "auto", t: "rca", car: "k1", d: "2026-12-20", rep: 12, ex: 1 },
  { id: "p1", g: "per", t: "prog", n: "Dentist", d: "2026-12-20", rep: 0, auto: false }, { id: "p2", g: "per", t: "zi", n: "Ana", d: "2027-01-10", rep: 12, auto: true }, { id: "p3", g: "per", t: "ev", n: "Concert", d: "2026-12-20", sp: true },
  { id: "d1", g: "doc", t: "pas", n: "Ana", d: "2027-05-01", rep: 60, p: 300 }, { id: "d2", g: "doc", t: "ci", n: "", d: "2026-12-14", rep: 0 }, { id: "c1", g: "casa", t: "cen", n: "Apt", d: "2026-12-16", rep: 24 }, { id: "c2", g: "casa", t: "xc", n: "", d: "2026-12-10", rep: 0 },
  { id: "s1", g: "san", t: "den", n: "Ana", d: "2026-12-12", rep: 6 }, { id: "t1", g: "fis", t: "imp", n: "", d: "2027-03-31", rep: 12, p: "150" }, { id: "t2", g: "fis", t: "du", d: "2026-05-25", rep: 12 },
  { id: "u1", g: "sub", t: "sub", n: "Netflix", p: 40, c: "m", d: "2026-12-20" },
];
const renewIn = [], few = rItems.filter((z) => ["a1", "f1", "u1", "p1"].includes(z.id));
rItems.forEach((it) => renewIn.push([rst([structuredClone(it)]), it.id, NOW0]));
renewIn.push(
  [rst(few), "nope", NOW0],
  // obiceiul: 40 de intrări se taie la ultimele 40; duminică 00:05; seara târziu
  [rst(few, { hab: Array.from({ length: 40 }, (_, i) => [i % 7, i % 24]) }), "a1", "2026-12-16T23:30:00"], [rst(few, { hab: [[1, 9]] }), "f1", "2026-12-20T00:05:00"], [rst(few, { hab: [[1, 9], [2], "a"] }), "a1", NOW0],
  // clipa liniștită: nimic deschis luna asta după mutare
  [rst([{ id: "z1", g: "auto", t: "itp", car: "k1", d: "2026-12-20", rep: 12 }]), "z1", NOW0], [rst([{ id: "z1", g: "auto", t: "itp", car: "k1", d: "2026-12-20", rep: 12 }], { peakM: "2026-12" }), "z1", NOW0],
  [rst([{ id: "z1", g: "auto", t: "itp", car: "k1", d: "2026-12-20", rep: 12 }, { id: "z2", g: "fac", t: "cur", d: "2026-12-28" }]), "z1", NOW0], [rst([{ id: "z1", g: "auto", t: "itp", car: "k1", d: "2026-12-20", rep: 12 }, { id: "z2", g: "fac", t: "cur", d: "2026-12-28", k: true }, { id: "z3", g: "sub", t: "sub", d: "2026-12-18" }, { id: "z4", g: "auto", t: "alt", d: "2026-12-01", ex: 1 }]), "z1", NOW0],
  [rst([{ id: "z1", g: "auto", t: "itp", car: "k1", d: "2027-01-20", rep: 0 }]), "z1", NOW0], [rst([{ id: "z1", g: "sub", t: "sub", d: "2027-01-20" }]), "z1", NOW0], [rst([{ id: "z1", g: "per", t: "zi", d: "2027-01-20", rep: 12, auto: true }]), "z1", NOW0],
  [rst([{ id: "z1", g: "per", t: "prog", d: "2026-12-20", rep: 0 }]), "z1", NOW0], [rst([{ id: "z1", g: "auto", t: "itp", car: "k1", d: "2026-12-20", rep: 0 }]), "z1", NOW0],
  [rst(few, { peakM: 5 }), "f1", NOW0], [{ items: [{ id: "q", g: "auto", t: "rca", d: "2027-01-01", rep: 12, kmi: 1, car: "k1" }], cars: [{ id: "k1", km: "100" }] }, "q", NOW0],
);
const renewOut = renewIn.map(([state, id, now]) => ({ in: { state, id, now }, out: act.renewRun(state, id, ms(now)) }));

const sItems = [{ id: "n1", g: "per", t: "prog", n: "A", d: "2026-12-17" }, { id: "n2", g: "fac", t: "cur", d: "2026-12-16" }, { id: "n3", g: "auto", t: "rca", d: "2026-12-20" }, { id: "n4", g: "casa", t: "cen", d: "2026-12-30", snc: 2 }, { id: "n5", g: "doc", t: "ci", d: "2027-03-01", snc: "x" }, { id: "n6", g: "auto", t: "itp", d: "2026-12-15" }, { id: "n7", g: "auto", t: "itp", d: "" }, { id: "n8", g: "auto", t: "itp", d: "2026-12-18", snz: "2026-12-17T05:00:00.000Z" }];
const habs = [undefined, [[2, 18], [4, 9]], [[2, 18], [2, 19], [2, 18], [4, 9], [2, 20]], [[0, 7], [0, 8], [0, 22], [1, 3]], [[5, 23], [5, 23], [5, 1], [6, 6], "x", [1]]];
const snzIn = [];
for (const now of ["2026-12-16T08:00:00", "2026-12-16T23:30:00", "2026-12-16T19:59:00", "2026-12-16T20:00:00", "2026-12-15T10:00:00", "2026-12-15T19:00:00", "2026-12-20T06:15:00", "2026-12-31T21:00:00"])
  for (const hab of habs) snzIn.push([{ items: sItems, nt: { d: 7, h: "09:00" }, ...(hab ? { hab } : {}) }, now]);
const dstItems = ["2027-03-29", "2027-03-28", "2027-11-01", "2027-10-31"].map((d, i) => ({ id: "w" + i, g: "auto", t: "rca", d }));
snzIn.push([{ items: dstItems }, "2027-03-25T10:00:00"], [{ items: dstItems }, "2027-10-28T10:00:00"]);
snzIn.push([{ items: sItems, nt: { d: 7, h: "07:30" }, hab: habs[2] }, "2026-12-16T12:00:00"], [{ items: sItems, nt: { d: 7, h: "xx" } }, "2026-12-16T12:00:00"], [{ items: sItems }, "2026-12-16T12:00:00"], [{ items: sItems, nt: { h: "23:30" } }, "2026-12-16T22:00:00"]);
const snzStates = [], snzOut = snzIn.flatMap(([state, now]) => state.items.map((it) => { const st = { ...state, items: [it] }, k = JSON.stringify(st); let si = snzStates.findIndex((z) => JSON.stringify(z) === k); if (si < 0) si = snzStates.push(st) - 1;
  return { s: si, id: it.id, now, out: act.snzRun(st, it.id, ms(now)).map((o) => ({ label: o.label, until: o.until, snz: o.after.items[0].snz, snc: o.after.items[0].snc })) } }));

const ruleSets = [null, { itp: { first: 24 } }, { itp: { first: "48", next: "x", old: 6, oldAge: 5 } }, { itp: null }, { itp: [1] }, { fx: { EUR: 4.9 } }, { fx: null }, { v: "x", early: [1], rov: { note: "n" } }, { extra: { a: 1 }, links: { rca: [["x", "https://y"]] } }, [1, 2], { itp: { first: 0, next: 0, old: 0, oldAge: 0 } }];
const rlOut = ruleSets.map((r) => ({ in: r, out: act.rlRun(r) }));
const frs = ["2023-12-20", "2023-12-10", "2023-12-16", "2014-06-15", "2011-05-05", "2022-02-28", "2026-02-30", "", "abc", "2026-12-16", "2030-01-01", "2012-12-16", "2014-12-16", "2002-02-02"];
const itpOut = [0, 1, 2, 4, 10].map((i) => ruleSets[i]).flatMap((r) => frs.map((fr) => ({ in: { fr, rules: r }, out: act.itpRun(fr, r, ms(NOW0)) })));
const fxItems = () => [{ id: "e", g: "sub", t: "sub", cu: "EUR", pa: 10, p: 40 }, { id: "u", g: "sub", t: "sub", cu: "USD", pa: "9.99", p: "x" }, { id: "b", g: "sub", t: "sub", cu: "GBP", pa: 7.5 }, { id: "c", g: "sub", t: "sub", cu: "CHF", pa: 3, p: 16.2 },
  { id: "k", g: "sub", t: "sub", cu: "CAD", pa: 3, p: 1 }, { id: "r", g: "sub", t: "sub", cu: "RON", pa: 3, p: 1 }, { id: "n", g: "sub", t: "sub", pa: 3, p: 1 }, { id: "z", g: "sub", t: "sub", cu: "EUR", pa: 0, p: 1 }, { id: "o", g: "fac", t: "cur", cu: "EUR", pa: 3, p: 1 }, { id: "ok", g: "sub", t: "sub", cu: "EUR", pa: 10, p: 50 }];
const fxs = [null, { EUR: 5.1, USD: "4.7" }, { EUR: "abc", USD: -1, GBP: 0 }, {}, "x", [5], { EUR: 5, at: "2026-12-16" }];
const fxCombos = [[null, null], [fxs[1], null], [fxs[2], null], [fxs[3], null], [fxs[4], null], [fxs[5], null], [fxs[6], null], [null, { fx: { EUR: 4.97 } }], [null, { fx: null }], [fxs[2], { fx: { EUR: 4.97, USD: 4.6 } }], [null, { fx: "x" }]];
const fxOut = fxCombos.map(([fx, rules]) => ({ in: { state: { items: fxItems() }, fx, rules }, out: act.fxRun({ items: fxItems() }, fx, rules, ms(NOW0)) }));
const rateOut = fxCombos.flatMap(([fx, rules]) => ["EUR", "USD", "RON", "CAD", "", null, "GBP"].map((cu) => ({ in: { cu, fx, rules }, out: act.rateRun(cu, fx, rules) })));
const pToday = (n) => { const d = new Date(2026, 11, 16 + n); return d.getFullYear() + "-" + String(d.getMonth() + 1).padStart(2, "0") + "-" + String(d.getDate()).padStart(2, "0"); };
const pg = [["sub", "sub"], ["auto", "itp"], ["auto", "alt"], ["auto", "xa"], ["fac", "cur"], ["fac", "xf"], ["fis", "imp"], ["fis", "xt"], ["casa", "cen"], ["casa", "xc"], ["san", "den"], ["doc", "ci"], ["doc", "cb"],
  ["per", "zi"], ["per", "onom"], ["per", "anv"], ["per", "prog"], ["per", "ev"], ["per", "alt"]];
const primExtras = [{}, { n: "Ana", auto: true, rep: 12 }, { n: "  ", auto: true, rep: 12 }, { auto: true, rep: 12 }, { auto: false, rep: 0, sp: true }, { auto: true, rep: 12, sp: false }, { ex: 1 }, { ex: 1, auto: true, rep: 12 }, { auto: true, rep: 12, spd: "=d" }];
const primOffs = [-3, 0, 1, 5, 25, 60], primNt = [7, 1, 30];
const primX = (g, t, off, ei) => { const x = { id: "x", g, t, n: "", d: pToday(off), ...primExtras[ei] }; if (x.spd === "=d") x.spd = x.d; return x };
// [grup, tip, zile față de azi, indexul extra, nt.d, rezultat]; nt.d 1 și 30 doar pentru grupul „per”, singurul la care „Amână” poate fi primul buton
const primOut = [];
for (const [g, t] of pg) for (const off of primOffs) for (let ei = 0; ei < primExtras.length; ei++) for (const ntd of g === "per" ? primNt : [7])
  primOut.push([g, t, off, ei, ntd, act.primRun({ items: [primX(g, t, off, ei)], nt: { d: ntd } }, primX(g, t, off, ei), ms(NOW0))]);
const primOdd = [{ id: "x", g: "per", t: "zi", n: "Ana", d: "", auto: true }, { id: "x", g: "per", t: "zi", n: "Ana", d: "2026-02-30", auto: true }, { id: "x", g: "xyz", t: "q", d: pToday(3) }].map((x) => ({ x, out: act.primRun({ items: [x], nt: { d: 7 } }, x, ms(NOW0)) }));
// Categoria unui abonament (q8j): numele și categoria aleasă, inclusiv diacritice, „fac”, categorii necunoscute și nume goale.
const catIn = [["Netflix"], ["HBO Max"], ["Maxim"], ["Spotify Premium"], ["iCloud+"], ["Google One"], ["Orange"], ["Digi"], ["Digitalizare"], ["Sala de fitness"], ["Salată"], ["World Class"], ["PlayStation Plus"], ["Gazeta Sporturilor"], ["Libertatea"], ["Chirie"], [""], [null],
  ["Netflix", "joc"], ["Netflix", "fac"], ["Netflix", "xyz"], ["Ceva", "tel"], ["Ceva", "alt"], ["MICROSOFT 365"], ["Amazon Prime"], ["Stay Fit"], [" youtube premium "]];
const abCatOut = catIn.map(([n, cat]) => ({ in: { n, cat: cat ?? null }, out: act.abCatOf({ n, g: "sub", cat }) }));
abCatOut.push({ in: { n: "Digi", cat: null, g: "fac" }, out: act.abCatOf({ n: "Digi", g: "fac" }) });
// Foaia de editare Auto (q8a, 2b2 Task 6): „Calculează data ITP”, durata rovinietei, norma Euro, sfinții din „Onomastică” și notele TIP.
const carsAt = (k0) => [{ id: "k1", n: "B 123 ABC", ...k0 }, { id: "k2", n: "Alta", fr: "2010-05-05" }];
const goDrafts = [{ id: "a1", g: "auto", t: "itp", car: "k1", n: "B 123 ABC", d: "2026-12-30", rep: 24 }, { g: "auto", t: "itp", car: "k2", n: "Alta", d: "2027-01-05", rep: 0 }, { g: "auto", t: "itp", car: "new", n: "Logan", d: "2027-01-05", rep: 24 }, { g: "auto", t: "itp", car: "zz", d: "2027-01-05", fr: "2020-01-01" }];
const goFrs = ["2023-12-20", "2014-06-15", "2011-05-05", "2012-12-16", "2012-12-17", "2014-12-16", "2026-02-30", "", "abc", "2030-01-01"];
const goRules = [ruleSets[0], ruleSets[1], ruleSets[2], ruleSets[10]];
const goOut = goDrafts.flatMap((c, ci) => goFrs.flatMap((fr, fi) => goRules.map((r, ri) => ({ in: { car: ci, draft: c, fr, rules: r, k0: (ci + fi) % 2 ? { fr: "2000-01-01" } : {} }, out: act.itpGoRun({ cars: carsAt((ci + fi) % 2 ? { fr: "2000-01-01" } : {}), items: [] }, c, fr, r, ms(NOW0)) }))));
const rovDrafts = [{ g: "auto", t: "rov", car: "k1", d: "2027-02-01", rep: 12 }, { id: "r1", g: "auto", t: "rov", car: "k1", d: "2027-02-01", rep: 12, dur: 365 }, { g: "auto", t: "rov", car: "k1", d: "", rep: 0 }, { id: "r2", g: "auto", t: "rov", car: "k1", d: "x", rep: 0 }, { id: "r3", g: "auto", t: "rov", car: "k1", d: "2027-02-01", rep: 0, dur: 30 }];
const rovVals = ["0", "1", "10", "30", "60", "365", 365, "7"];
const rovOut = rovDrafts.flatMap((c) => rovVals.map((v) => ({ in: { draft: c, v }, out: act.rovDurRun({ cars: carsAt({}), items: [] }, c, v, ms(NOW0)) })));
const euOut = [["e6", "k1"], ["", "k1"], ["ev", "zz"], ["e03", "k2"]].map(([v, car]) => ({ in: { v, draft: { g: "auto", t: "rov", car, d: "2027-02-01" } }, out: act.euSetRun({ cars: carsAt({}), items: [] }, { g: "auto", t: "rov", car, d: "2027-02-01" }, v) }));
const onomDrafts = [{ g: "per", t: "onom", n: "", d: "", rep: 0 }, { g: "per", t: "onom", n: "  ", d: "" }, { g: "per", t: "onom", n: "Ana Maria", d: "2027-05-05", rep: 0, auto: false }, { g: "per", t: "onom", d: "2027-05-05" }];
const onomNow = ["2026-12-16T10:00:00", "2026-12-27T10:00:00", "2026-12-28T00:00:00", "2027-01-01T09:00:00", "2027-03-23T09:00:00", "2027-07-25T23:00:00"];
const onomOut = onomDrafts.flatMap((c) => onomNow.flatMap((now) => [..."0123456789", "10", "11", "12", "13", "14", "15", "16", "", "x"].filter((v, i, a) => a.indexOf(v) === i && v.length <= 2).map((v) => ({ in: { draft: c, i: v, now }, out: act.onomRun(c, v, ms(now)) }))));
const tipRules = [null, { tips: { igz: "X igz", rca: "Y rca", zzz: "Z", cen: "C cen", ci: "CI nou", cb: "CB nou", pas: "PAS nou" } }, { tips: { pad: 5, du: "" } }, { v: 1 }];
const tipOut = tipRules.map((r) => ({ in: r, out: act.tipRun(r) }));
const autoItems = [{ g: "auto", t: "rov", car: "k1", d: "2027-02-01" }, { g: "auto", t: "rov", car: "k1", d: "2027-02-01", dur: 30, eu: "e6" }, { g: "auto", t: "rov", car: "k1", dur: "60", eu: "ev" }, { g: "auto", t: "rov", car: "k1", dur: 365, eu: "e45" }, { g: "auto", t: "rov", car: "k1", dur: 10, eu: "x" }, { g: "auto", t: "rov", car: "k1", dur: 5, eu: "e03" },
  { g: "auto", t: "rov", car: "k3", dur: 365 }, { g: "auto", t: "rov", car: "k3", dur: 1, eu: "" }, { g: "auto", t: "rov", car: "k2", dur: 0 }, { g: "auto", t: "itp", car: "k1" }, { g: "auto", t: "itp", car: "k2" }, { g: "auto", t: "itp", car: "k1", fr: "2015-01-01" }, { g: "auto", t: "itp", car: "k2", fr: "" }];
const autoStates = [{ cars: [{ id: "k1", n: "A" }, { id: "k2", n: "B", fr: "2010-05-05", eu: "e03" }, { id: "k3", n: "C", eu: "e6", fr: "2020-02-02" }], items: [] }];
const rovRules = [ruleSets[0], { rov: { dur: [[1, "1 zi"], [30, "30"]], p12: { e6: 99 }, p: { 30: { e6: 7.5 } }, pv: "", note: "N" } }, { rov: { p12: null, p: { 1: null }, dur: null } }, ruleSets[7]];
const autoOut = autoItems.flatMap((c) => rovRules.map((r) => ({ in: { draft: c, rules: r }, out: act.autoRun(autoStates[0], c, r) })));
const oc = { itpGo: goOut, rovDur: rovOut, euSet: euOut, onom: onomOut, tip: tipOut, auto: { state: autoStates[0], cases: autoOut }, eun: act.EUN, cars: carsAt({}) };
writeFileSync(join(out, "actions-cases.json"), JSON.stringify({ today: TODAY, now: NOW0, zone: "Europe/Bucharest", abCat: abCatOut, edit6: oc, renew: renewOut, snooze: { states: snzStates, cases: snzOut }, rl: rlOut, itp: itpOut, fx: fxOut, rate: rateOut, primary: { extras: primExtras, offs: primOffs, cases: primOut, odd: primOdd } }));
// Etapa 4b: evenimentele de viață (q9w), profilul (q5f), pașii (q5f), săptămâna (q5c, cu învelitoarea din q9w), anul (q5f) și costul mașinii (q5e). Fiecare are o singură definiție pe site, cu excepțiile verificate mai jos.
{ const all = readFileSync(join(root, "src/build.sh"), "utf8").match(/^cat .*$/m)[0].match(/q\w+(?=\.html)/g).map((p) => readFileSync(join(root, `src/parts/${p}.html`), "utf8")).join("\n");
  // Numărul de scrieri pe site, cu tot cu proprietăți (`PSUG.apt=`), adăugări și `Object.assign`; toate sunt și în oracol. Un număr schimbat: o scriere nouă, de adus și aici. Tabelele din etapele vechi sunt și ele verificate.
  // profSkip: q5h adaugă doar redesenarea foii.
  for (const [fn, n] of Object.entries({ LEV: 1, lifeOpen: 1, lifeAdd: 1, PROF: 1, PSUG: 4, profSugs: 1, profSave: 1, profHide: 1, profSkip: 2, profAdd: 1, STP: 3, stepAdd: 1, stepTg: 1, stepDel: 1, stepTag: 1, wkKey: 1, wkBody: 2, wkCard: 1, yrData: 1, carCost: 1, habRec: 1,
    TYN: 7, RULES0: 1, GUIDE0: 1, SVC: 1, CXG: 1, ABC: 2, TIP: 2, ONOM: 1, EUN: 1, XT: 3, AT: 2, PT: 2, GN: 2, GORD: 1 })) {
    const at = `\\b${fn}(\\.\\w+|\\[[^\\]=]*\\]?\\])*`, k = all.match(new RegExp(`function ${fn}\\(|${at}\\s*=(?![=>])|${at}\\.(push|unshift|splice)\\(|Object\\.assign\\(${fn}\\b`, "g"))?.length;
    if (k !== n) throw new Error(`${fn}: ${k} scrieri pe site, așteptam ${n}`); } }
const hook = (t, at, add) => { if (t.split(at).length !== 2) throw new Error("nu găsesc o singură dată: " + at); return t.replace(at, () => add + at); };
const wk4 = hook(slice(q5c, "const wkKey=", "function wkShow(", "wkKey+wkBody+wkCard q5c"), " if(!a.length)return `<div class=\"mu\"", " W={list:a.map(x=>x.id),subs:sum};\n")
  + hook(slice(q9w, "{const wb=wkBody;", "function jumpTo(", "wkBody q9w"), " return h+`<div class=\"wkb\"", " Object.assign(W,{days:days.map(d=>[fmt(d.d),d.n]),top:days.indexOf(top),pay,bd,pri:pri.map(x=>x.id)});\n");
const mk4 = (zone) => { process.env.TZ = zone; return new Function(`const RealDate=globalThis.Date;let NOW=0;const Date=class extends RealDate{constructor(...a){if(a.length)super(...a);else super(NOW)}static now(){return NOW}};
let S,cur=null,FIL="all",TAB="agenda",UC=0,W=null,KN="";const uid=()=>"u"+(++UC),save=()=>{},render=()=>{},swap=()=>{},closeSheet=()=>{},openSheet=()=>{},toast=()=>{},drawItem=()=>{},grab=()=>{},gate=()=>false,can=()=>true,esc=s=>String(s),nice=s=>s,money=n=>String(n),LOC=()=>"ro",FREE_ITEMS=Infinity,$=i=>i=="st_n"?{value:KN}:undefined;
const ${dayMs};${["td", "plus"].map((n) => grab(src, new RegExp(`^const ${n}=.*;$`, "m"), n)).join("\n")}
${q2Agenda.join("\n")}\n${lfc}\n${q3aAgenda.join("\n")}\n${q3cAgenda.join("\n")}\n${q8aTyn}\n${q8aTypes}\n${grab(q3c, /^const PAIDG=.*;$/m, "PAIDG")}\n${w9Guide}\n${grab(q9w, /^function habRec\(\)\{.*\}$/m, "habRec")}
${slice(q9w, "const LEV={", "/* în meniul „+”", "LEV+lifeOpen+lifeAdd q9w")}
${slice(q5f, "const PROF=[", "/* căutare în toată aplicația", "profil+pași q5f")}
${grab(q8a, /^STP\.rgz=.*;$/m, "STP q8a")}\n${grab(q8a, /^PSUG\.apt=.*;$/m, "PSUG q8a")}
${wk4}
${grab(q4c, /^const addD=.*;$/m, "addD")}\n${slice(q5f, "function yrData(){", "function yrShow(", "yrData q5f")}\n${slice(q5e, "function carCost(k){", "/* calendar lunar", "carCost q5e")}
const j=v=>JSON.parse(JSON.stringify(v)),set=(st,now)=>{S=structuredClone(st);NOW=+new RealDate(now);UC=0};
const life=(st,k,base,now)=>{set(st,now);LE={k,d:base??"",off:{}};lifeOpen();return j(LE)};
const steps=x=>{const m=stepTag(x).match(/>(\\d+)\\/(\\d+) /);return{sug:[...stepBox(x).matchAll(/>\\+ (.*?)<\\/button>/g)].map(b=>b[1]),progress:m?[+m[1],+m[2]]:null}};
return {TYN,LEV,PROF,PSUG,STP,life,
lifeAdd:(st,k,base,now,off)=>{life(st,k,base,now);off.forEach(i=>LE.rows[i].on=false);lifeAdd();return j(S)},
sugs:st=>{set(st,0);return profSugs().map(s=>[s.g,s.t])},sel:(st,l)=>{set(st,0);PSEL=l;profSave();return j(S)},hide:st=>{set(st,0);profHide();return j(S)},skip:(st,id)=>{set(st,0);profSkip(id);return j(S)},draft:id=>{set({items:[]},0);profAdd(id);return j(cur)},
steps:(st,id)=>{set(st,0);cur={id};return steps(S.items.find(x=>x.id==id))},step:(st,id,fn,a)=>{set(st,0);cur={id};KN=typeof a=="string"?a:"";fn=="add"?stepAdd():fn=="toggle"?stepTg(a):stepDel(a);return j(S)},
week:(st,now)=>{set(st,now);W=null;wkBody();return{...j(W),key:wkKey(),show:wkCard()!==""}},
year:(st,now)=>{set(st,now);return j(yrData())},car:(st,id,now)=>{set(st,now);const m=carCost({id}).match(/: (.*) lei, din (\\d+) /);return m?[+m[1],+m[2]]:null}}`)(); };
const l4 = mk4("UTC"), l4b = mk4("Europe/Bucharest"); process.env.TZ = "Europe/Bucharest";
const in4 = (e, zone, f) => { process.env.TZ = zone; try { return f(e); } finally { process.env.TZ = "Europe/Bucharest"; } };
// Site-ul adună 24 de ore, nu zile: în UTC același cod dă zilele din calendar (`rows`), iar în București greșește peste schimbarea orei (`ro`).
const lifeCars = [{ id: "k1", n: "Dacia Șerban", fr: "2020-01-01" }, { id: "k2", n: "B 123 ABC" }];
const lifeItem = (id, g, t, n, o = {}) => ({ id, g, t, n, d: "2027-05-05", rep: 0, note: "", ...o });
const lifeStates = {
  "goală": { cars: [], items: [] }, "o mașină": { cars: lifeCars, items: [lifeItem("a", "per", "zi", "Ana", { zz: { k: 1 } })], xyz: [1], hab: [[1, 2]] }, "fără `cars`": { items: [], hab: Array.from({ length: 40 }, (_, i) => [i % 7, i % 24]) },
  "unele există": { cars: lifeCars, items: [lifeItem("a", "auto", "rca", "Dacia Șerban", { car: "k1" }), lifeItem("b", "auto", "itp", "B 123 ABC", { car: "k2" }), lifeItem("c", "auto", "rov", "Exemplu", { car: "k1", ex: 1 }), lifeItem("d", "per", "alt", "Preaviz la chirie"), lifeItem("e", "fac", "gaz", "Engie"), lifeItem("f", "doc", "ci", "Adresa nouă în buletin"),
    lifeItem("g", "doc", "xd", "certificat de naștere"), lifeItem("h", "san", "med", "Control pediatru"), lifeItem("i", "per", "alt", "Invitațiile"), lifeItem("j", "per", "prog", "Contract și fișa postului"), lifeItem("k", "doc", "pas", "Verifică pașaportul", { ex: 0 })] },
  "fără mașini, cu termene auto": { cars: [], items: [lifeItem("a", "auto", "rca", "Veche"), lifeItem("b", "fis", "imp", "Impozit mașină")] }, "câmpuri lipsă": { cars: [], items: [{ id: "a" }, {}, { g: 5, t: null, n: { x: 1 } }, { g: "auto", t: "rca", ex: "da" }] },
};
const lifeDays = [["2026-12-16", null], ["2026-12-16", "2026-12-16"], ["2027-01-31", "2027-01-31"], ["2027-01-15", "2028-02-29"], ["2028-02-29", "2028-02-29"], ["2027-06-01", "2027-03-28"], ["2026-12-31", "2027-01-01"], ["2026-12-16", "2026-10-01"], ["2026-12-16", "2027-02-01"], ["2027-03-20", "2027-03-27"], ["2027-10-01", "2027-10-31"], ["2027-10-20", "2027-10-25"], ["2027-03-01", "2027-10-02"], ["2027-10-31", null], ["2027-03-28", null]];
const lifeRows = Object.entries(lifeStates).flatMap(([state, st]) => Object.keys(l4.LEV).flatMap((kind) => (state == "goală" || state == "o mașină" ? lifeDays : lifeDays.slice(0, 3)).map(([today, base]) => {
  const run = (e) => e.life(st, kind, base, today + "T12:00:00"), u = in4(l4, "UTC", run), b = in4(l4b, "Europe/Bucharest", run);
  return { state, kind, today, base: u.d, asked: base, rows: u.rows.map(({ i, g, t, n, d, rep, dup }) => [i, g, t, n, d, rep, dup]), ro: b.rows.map((r) => r.d) }; })));
const lifeAdds = Object.entries(lifeStates).flatMap(([state, st]) => Object.keys(l4.LEV).filter((kind) => kind != "car" || st.cars).flatMap((kind) => [[], [0, 2]].map((off, i) => { const now = i ? "2027-01-31T23:59:00" : "2026-12-20T00:00:00", base = i ? "2027-01-31" : "2027-04-01"; return { state, kind, now, base, off, out: in4(l4, "UTC", (e) => e.lifeAdd(st, kind, base, now, off)) }; })));
writeFileSync(join(out, "life-cases.json"), JSON.stringify({ states: lifeStates, rows: lifeRows, adds: lifeAdds }));
const pfItems = [lifeItem("a", "auto", "itp", "Dacia"), lifeItem("b", "fac", "cur", "Enel", { ex: 1 }), lifeItem("c", "casa", "pad", ""), lifeItem("d", "auto", "vac", "tip din alt grup"), {}];
const pfStates = [{ items: [], prof: null }, { items: pfItems }, { items: pfItems, prof: {} }, ...[["car"], ["apt", "house", "rent"], ["rent", "house", "apt"], ["pet", "kids", "car"], ["necunoscut", "car", "car"], []].map((sel) => ({ items: pfItems, prof: { sel, skip: ["fac:chi", "san:dep", 5], hide: false, zz: 1 }, xyz: 1 })), { items: [], prof: { sel: ["car", "apt", "house", "rent", "kids", "pet"], hide: true } }, { items: [], prof: { sel: ["car"], skip: null } }];
writeFileSync(join(out, "profile-cases.json"), JSON.stringify({ cases: pfStates.map((state) => ({ state, sugs: l4.sugs(state), hide: l4.hide(state), select: [["car", "pet"], []].map((l) => [l, l4.sel(state, l)]), skip: state.prof ? l4.skip(state, "fac:cur") : null })),
  drafts: Object.values(l4.PSUG).flat().map(([g, t]) => ({ g, t, out: l4.draft(g + ":" + t) })) }));
const stItems = [{ id: "a", g: "auto", t: "itp", n: "Dacia", d: "2027-01-05", zz: 1 }, { id: "b", g: "auto", t: "rca", ss: [{ t: "Compară oferte", dn: true, zz: 1 }, { t: "Sună la agent", dn: false }] }, { id: "c", g: "per", t: "alt", ss: "x" }, { id: "d", g: "doc", t: "pas", ss: Array.from({ length: 12 }, (_, i) => ({ t: "Pas " + i, dn: i % 2 == 0 })) },
  { id: "e", g: "fis", t: "du", ss: [{ t: "Plătește", dn: 1 }, { t: "Adună actele", dn: true }, { t: "Completează declarația", dn: "da" }] }, { id: "f", ss: [] }, { id: "g", t: "zzz", ss: [{ t: 5 }, {}] }, { id: "h", g: "casa", t: "rgz", ss: [{ t: "Programează revizia", dn: true }] }, { id: "i", g: "fac", t: "idx" }], stSt = { items: stItems, xyz: 1 };
const stIn = stItems.map((x) => x.id).flatMap((id) => [...["  Pas nou cu ăîșț ", "", "   ", "x".repeat(70), " " + "y".repeat(59) + "  z", "\u00a0nbsp\u00a0", "a".repeat(59) + "👍", "Compară oferte"].map((a) => [id, "add", a]), ...["toggle", "remove"].flatMap((f) => (Array.isArray(stItems.find((x) => x.id == id).ss) ? [0, 1, 11, 12] : []).map((i) => [id, f, i]))]).concat([["nope", "add", "x"], ["nope", "toggle", 0], ["nope", "remove", 0]]);
writeFileSync(join(out, "steps-cases.json"), JSON.stringify({ state: stSt, items: stItems.map(({ id }) => ({ id, ...l4.steps(stSt, id) })), cases: stIn.map(([id, fn, a]) => ({ id, fn, a, out: l4.step(stSt, id, fn, a).items })) }));
// Săptămâna: o agendă în jurul fiecărei zile (de la -1 la +8), în alt fel amestecată, cu sume scrise ca text, lipsă sau negative.
const wkD = (s, n) => { const [y, m, d] = s.split("-").map(Number); return new Date(Date.UTC(y, m - 1, d + n)).toISOString().slice(0, 10); };
const wkItems = () => [["w1", "sub", "sub", 7, { p: 20.5 }], ["w2", "fac", "cur", 3, { p: "230,5" }], ["w3", "per", "zi", 3, { n: "Ștefan" }], ["w4", "auto", "rca", 6, { p: "900" }], ["w5", "sub", "sub", 0, { p: "40" }], ["w6", "per", "onom", 1, {}], ["w7", "per", "anv", 1, {}], ["w8", "sub", "sub", 3, { p: -5 }], ["w9", "fis", "xt", 2, { p: true }], ["wa", "sub", "sub", 8, { p: 99 }], ["wb", "fac", "gaz", -1, { p: 99 }], ["wc", "sub", "sub", 2, { p: 99, ex: 1 }], ["wd", "sub", "zi", 2, { p: "abc" }], ["we", "doc", "ci", 7, {}]]
  .map(([id, g, t, n, o]) => ({ id, g, t, d: wkD(wkToday, n), ...o })).concat([{ id: "wf", g: "fac", d: "" }, { id: "wg", g: "fac", d: "2026-02-30" }, { id: "wh" }, { id: "wi", d: 5 }]);
let wkToday = "";
const wkRun = (today, items, more = {}) => { const state = { items, nt: { wk: true }, wkd: "", ...more }; return { today, state, out: in4(l4, "UTC", (e) => e.week(state, today + "T12:00:00")), ro: in4(l4b, "Europe/Bucharest", (e) => e.week(state, today + "T00:30:00")) }; };
const weekCases = ["2026-12-16", "2026-12-28", "2027-01-01", "2027-01-03", "2028-02-27", "2027-03-26", "2027-10-29", "2027-10-31"].flatMap((d) => { wkToday = d; const all = wkItems(); return [wkRun(d, all), wkRun(d, [...all].reverse()), wkRun(d, all.filter((x) => ["w1", "we", "wa"].includes(x.id))), wkRun(d, all.filter((x) => ["w3", "w6"].includes(x.id)))]; })
  .concat([wkRun("2026-12-16", []), wkRun("2027-01-03", [], { wkd: "2026-12-28" }), wkRun("2027-01-04", [], { wkd: "2026-12-28" }), wkRun("2027-01-04", [], { wkd: "2027-01-04" }), wkRun("2026-12-16", [], { nt: {} }), wkRun("2026-12-16", [], { nt: { wk: 0 } }), wkRun("2026-12-16", [], { nt: { wk: 1 }, wkd: null })]);
const yrItems = [{ id: "a", g: "auto", t: "rca", car: "k1", hist: [{ d: "2025-12-31", p: 800, km: 1 }, { d: "2026-01-01", p: "900.5" }, { d: "2026-12-31", p: null }, { d: "2027-01-01", p: 50 }] }, { id: "b", g: "auto", t: "itp", car: "k1", hist: [{ d: "2026-02-30", p: 5 }, { d: "2026-02-28", p: -5 }, { p: 5 }, { d: "2026-06-06", p: "abc" }, { d: "2028-02-29", p: 7 }] },
  { id: "c", g: "fac", t: "cur", car: "k1", hist: [{ d: "2026-03-03", p: 230 }] }, { id: "d", g: "auto", t: "rov", car: "k2", hist: [{ d: "2026-05-05", p: 100 }] }, { id: "e", g: "auto", t: "rev", car: "k3" }, { id: "s1", g: "sub", t: "sub", p: 40, c: "m", k: true }, { id: "s2", g: "sub", t: "sub", p: 120, c: "y", k: 1 }, { id: "s3", g: "sub", p: 9, k: false }, { id: "s4", g: "sub", p: 9, k: true, ex: 1 }, { id: "s5", g: "fac", p: 9, k: true }];
const yrState = { items: yrItems, ch: { on: true, m: { "2026-03": { t: "Olărit cu Ștefan" }, "2025-12": { t: "Escaladă" }, "2026-11": { t: "Patinaj" }, "2027-01": { t: "Schi" } } }, tl: [{ id: 1, dn: true }, { id: 2 }, { id: 3, dn: 0 }, { id: 4, dn: "da" }],
  saved: [{ ts: Date.UTC(2026, 11, 31, 21, 59) }, { ts: Date.UTC(2026, 11, 31, 22, 0) }, { ts: Date.UTC(2025, 11, 31, 22, 30) }, { ts: String(Date.UTC(2026, 5, 1)) }, { ts: "abc" }, {}], ppl: { ana: { n: "Ana", given: [{ y: 2026, t: "Carte" }, { y: "2026", t: "Ceas" }, { y: 2025, t: "Vază" }, { t: "x" }] }, ion: { n: "Ion" } } };
const yrStates = [yrState, { items: [] }, { items: [{ id: "a" }], ch: null, tl: null, saved: null, ppl: null }, { items: [], ch: {}, tl: [], saved: [], ppl: {} }];
const yrZones = ["UTC", "Europe/Bucharest"], yrDays = ["2026-12-31", "2027-01-01", "2026-01-01", "2028-02-29", "2026-06-15"];
writeFileSync(join(out, "recap-cases.json"), JSON.stringify({ weeks: weekCases, years: yrStates.flatMap((state) => yrDays.flatMap((today) => yrZones.map((zone) => ({ state, today, zone, out: in4(zone == "UTC" ? l4 : l4b, zone, (e) => e.year(state, today + "T00:30:00")) })))),
  cars: ["k1", "k2", "k3", "nope"].flatMap((id) => ["2026-12-31", "2027-01-01", "2027-01-02", "2027-05-05", "2027-05-06", "2026-06-15", "2028-02-29", "2029-02-27", "2029-02-28", "2029-03-01"].map((today) => ({ id, today, out: l4b.car(yrState, id, today + "T00:30:00") }))), carState: yrState }));
// Valorile implicite ale site-ului (RULES0, ghidurile, evenimentele, profilul, pașii), citite de :core la rulare; generate, nu copiate de mână.
const mainRes = join(root, "android/core/src/main/resources/web");
mkdirSync(mainRes, { recursive: true });
writeFileSync(join(mainRes, "actions-defaults.json"), JSON.stringify({ rules: act.RULES0, guideTypes: act.guideTypes, guides: act.GUIDE0, svc: act.SVC, cxg: act.CXG, abc: act.ABC.map((a) => [a[0], a[1], a[2] ? a[2].source : null]), tip: act.TIP0, onom: act.ONOM, eun: act.EUN, tyn: l4.TYN, lev: l4.LEV, prof: l4.PROF, psug: l4.PSUG, stp: l4.STP }));

// Vederea agendei (2c): filtre, numărători, căutare, luna, zilele libere, insula. Utilizator gratuit (can()=false), deci mT(x)=max(1,maxT()).
// Expresiile din agenda() (filtrul și numărătoarea chips) și din islPaint/islToggle (eticheta „când”) sunt inline în site, nu funcții: le copiez aici, iar verificările de mai jos pică dacă textul lor se schimbă.
const q3aSrc = q3a, q8kText = q8kSrc;
for (const [t, e] of [[q3aSrc, 'filter(x=>FIL=="all"||x.g==FIL).sort((x,y)=>left(x.d)-left(y.d))'], [q3aSrc, 'const c=k=="all"?all.length:all.filter(x=>x.g==k).length'], [q8kText, 'd==0?"azi":d==1?"mâine":"în "+d+" zile"'], [q8kText, 'd==0?"Azi":d==1?"Mâine":"Peste "+d+" zile"']])
  if (!t.includes(e)) throw new Error("agenda/insula s-a schimbat: " + e);
const hol = new Function("holYear", "YS", "return " + holSrc.replace(/^const HOL=/, "").replace("[y-1,y,y+1,y+2]", "YS").replace(/;$/, ""));
const holMerged = (y) => hol(ag.holYear, [y]);
const D0 = (s) => new Date(+s.slice(0, 4), +s.slice(5, 7) - 1, +s.slice(8, 10));
const shift = (s, n) => { const d = D0(s); d.setDate(d.getDate() + n); return d.getFullYear() + "-" + String(d.getMonth() + 1).padStart(2, "0") + "-" + String(d.getDate()).padStart(2, "0"); };
const viewItems = (t) => [
  { id: "a1", g: "sub", t: "sub", n: "Netflix", p: 40, c: "m", d: shift(t, 5) },
  { id: "a2", g: "sub", t: "sub", n: "Spotify", p: 26, c: "m", d: shift(t, 7) },
  { id: "a3", g: "auto", t: "itp", n: "Dacia", d: shift(t, 29), rep: 24 },
  { id: "a4", g: "per", t: "zi", n: "Ana", d: shift(t, 11), rep: 12 },
  { id: "a5", g: "sub", t: "sub", n: "iCloud", p: 120, c: "y", d: shift(t, -2) },
  { id: "a6", g: "per", t: "prog", n: "Dentist", d: shift(t, 1) },
  { id: "a7", g: "auto", t: "rca", n: "Dacia", d: shift(t, 60), rep: 12 },
  { id: "a8", g: "fac", t: "cur", n: "Enel", p: 230, d: shift(t, 0) },
  { id: "a9", g: "sub", t: "sub", n: "Exemplu", p: 9, c: "m", d: shift(t, 2), ex: 1 },
  { id: "b1", g: "sub", t: "sub", n: "HBO", p: 30, c: "m", d: shift(t, 5) },
  { id: "b2", g: "casa", t: "cen", n: "Apartament", d: shift(t, 3) },
  { id: "b3", g: "doc", t: "pas", n: "Ana", d: "2026-12-25" },
  { id: "b4", g: "san", t: "vet", n: "Rex", d: "2028-02-29" },
  { id: "b5", g: "fis", t: "imp", n: "", d: "2025-06-01" },
  { id: "b6", g: "per", t: "ev", n: "Concert", d: shift(t, 14) },
];
const viewCases = [];
for (const today of ["2026-12-16", "2028-02-10", "2025-06-15"]) for (const ntd of [7, 2]) {
  ag.setTD(D0(today)); ag.setHol(hol(ag.holYear, [2025, 2026, 2027, 2028, 2029, 2030]).sort((a, b) => a[0] < b[0] ? -1 : 1));
  const items = viewItems(today), st = { items, nt: { d: ntd } }; ag.setS(structuredClone(st));
  const S = ag.S, all = S.items, ids = (a) => a.map((x) => x.id);
  const filt = (FIL) => all.filter((x) => FIL == "all" || x.g == FIL).sort((x, y) => ag.left(x.d) - ag.left(y.d));
  const filtered = Object.fromEntries(["all", ...ag.GORD].map((k) => [k, ids(filt(k))]));
  const chips = ["all", ...ag.GORD].map((k) => [k, k == "all" ? all.length : all.filter((x) => x.g == k).length]);
  const months = [-1, 0, 1, 2].map((cmo) => {
    ag.setCmo(cmo); const mkAll = (a) => [...ag.calView(a).matchAll(/<button class="cday([^"]*)" aria-label="([^"]*)" onclick="[^"]*">(\d+)(?:<i class="cd ([^"]*)"><\/i>)?<\/button>/g)].map((m) => ({
      day: +m[3], t: m[1].split(" ").includes("t"), h: m[1].split(" ").includes("h"), dot: m[4] === undefined ? null : m[4], count: +(m[2].match(/, (\d+) termen/)?.[1] ?? 0) }));
    const b = D0(today); b.setMonth(b.getMonth() + cmo, 1);
    return { cmo, off: (b.getDay() + 6) % 7, year: b.getFullYear(), month: b.getMonth() + 1, days: mkAll(all), daysSub: mkAll(filt("sub")) };
  });
  ag.setCmo(0);
  viewCases.push({ today, maxT: ag.maxT(), items, chips, filtered, months, upcoming: ids(all.filter((x) => !x.ex && ag.okDate(x.d) && ag.left(x.d) >= 0).sort((p, q) => ag.left(p.d) - ag.left(q.d)).slice(0, 10)),
    island: ag.islNext()?.id ?? null,
    // nxHtml e acum ținut doar ca verificare: aceleași 10 termene, în aceeași ordine
    nx: [...ag.nxHtml().matchAll(/onclick="nxGo\('([^']+)'\)"/g)].map((m) => m[1]) });
}
// islNext/nxHtml reale trebuie să dea aceeași listă ca expresiile de mai sus
for (const c of viewCases) { const byId = Object.fromEntries(c.items.map((x) => [x.id, x.d])); if (JSON.stringify(c.upcoming.map((i) => byId[i])) !== JSON.stringify(c.nx)) throw new Error("nxHtml diferă de lista upcoming"); }

// Căutarea: doar grupul „Termene” din srRun, pe `dia`.
const srToday = "2026-12-16"; ag.setTD(D0(srToday));
const srItemsList = [
  { id: "s1", g: "auto", t: "itp", n: "Mașină", d: "2026-12-20" }, { id: "s2", g: "auto", t: "rca", n: "masina soției", d: "2026-12-21", note: "la Țiriac" },
  { id: "s3", g: "per", t: "prog", n: "Ţânţar ședință", d: "2026-12-22" }, { id: "s4", g: "per", t: "prog", n: "Şcoală", d: "2026-12-23", note: "ŞEDINŢĂ cu părinții" },
  { id: "s5", g: "sub", t: "sub", n: "ITP abonament", d: "2026-12-24", p: 5, c: "m" }, { id: "s6", g: "sub", t: "sub", n: "Exemplu mașină", d: "2026-12-25", ex: 1, p: 5, c: "m" },
  { id: "s7", g: "fac", t: "gaz", n: "Casă", d: "2026-12-26", p: 10 }, { id: "s8", g: "san", t: "den", n: "Î în î", d: "2026-12-27" },
  ...Array.from({ length: 14 }, (_, i) => ({ id: "t" + i, g: "per", t: "prog", n: "Test număr " + i, d: shift(srToday, 3 + i) })),
];
ag.setS({ items: srItemsList, nt: { d: 7 } });
const srQueries = ["masina", "Mașină", "MAȘINĂ", "MASINA", "itp", "ITP", "tantar", "ŢÂNŢAR", "sedinta", "ședin", "scoala", "Şcoală", "abonam", "Abonamente", "stomatolog", "î", "ma", "a", "", " ", "  masina  ", "test", "TEST NUM", "zzzz", "iî", "Casa", "gaz", "factur"];
const search = { today: srToday, state: { items: srItemsList, nt: { d: 7 } }, queries: srQueries.map((q) => ({ q, ids: ag.srItems(q)?.map((x) => x.id) ?? null })) };

// Zilele libere: holYear (listele brute) și HOL (aceeași îmbinare, pe un singur an).
const years = [2025, 2026, 2027, 2028, 2029, 2030];
const holidays = { raw: Object.fromEntries(years.map((y) => [y, ag.holYear(y)])), merged: Object.fromEntries(years.map((y) => [y, holMerged(y)])) };
// Insula vie: `urg()` și insigna `urgent()`, pe termene expirate, de azi, amânate (cu oră, cu zi, stricat), exemple și fără dată.
const urgentCases = [];
for (const today of ["2026-12-16", "2028-02-10"]) for (const ntd of [7, 1, undefined]) {
  ag.setTD(D0(today)); const now = Date.parse(today + "T12:00:00Z"); ag.setNow(now);
  const iso = (ms) => new Date(now + ms).toISOString();
  const items = [
    { id: "u1", g: "sub", t: "sub", n: "Expirat", p: 5, c: "m", d: shift(today, -3) }, { id: "u2", g: "fac", t: "cur", n: "Azi", p: 9, d: shift(today, 0) },
    { id: "u3", g: "per", t: "prog", n: "Mâine", d: shift(today, 1) }, { id: "u4", g: "auto", t: "itp", n: "Dacia", d: shift(today, 3), rep: 24 },
    { id: "u5", g: "auto", t: "rca", n: "Dacia", d: shift(today, 7), rep: 12 }, { id: "u6", g: "per", t: "ev", n: "Opt zile", d: shift(today, 8) },
    { id: "u7", g: "per", t: "ev", n: "Departe", d: shift(today, 30) }, { id: "u8", g: "sub", t: "sub", n: "Exemplu", p: 1, c: "m", d: shift(today, -1), ex: 1 },
    { id: "u9", g: "per", t: "prog", n: "Amânat", d: shift(today, 0), snz: iso(3600e3) }, { id: "ua", g: "per", t: "prog", n: "Amânare trecută", d: shift(today, 0), snz: iso(-3600e3) },
    { id: "ub", g: "per", t: "prog", n: "Amânat pe zi", d: shift(today, 2), snz: shift(today, 1) }, { id: "uc", g: "per", t: "prog", n: "Amânat azi", d: shift(today, 2), snz: today },
    { id: "ud", g: "per", t: "prog", n: "Stricat", d: shift(today, 2), snz: "mâine" }, { id: "uf", g: "per", t: "prog", n: "Gol", d: "" },
    { id: "ug", g: "doc", t: "pas", n: "Azi 2", d: shift(today, 0) },
  ];
  const st = ntd === undefined ? { items } : { items, nt: { d: ntd } }; ag.setS(structuredClone(st));
  urgentCases.push({ today, now: iso(0), state: st, urg: ag.urg().map((x) => x.id), badge: ag.urgent() });
}
writeFileSync(join(out, "view-cases.json"), JSON.stringify({ cases: viewCases, search, tyn: ag.TYN, gn: ag.GN, holidays, urgentCases }));

// Mașinile (q3a saveCar/delCar) și „Taxe obișnuite” (q3c fisPack): funcțiile reale ale site-ului, cu foaia și DOM-ul înlocuite.
const carSrc = slice(q3a, "function saveCar(){", "function addForCar(", "saveCar+delCar q3a");
const fisSrc = slice(q3c, "function fisPack(){", "/* ---- listă: carduri", "fisPack q3c");
const cw = new Function(`let S,CE={id:"",n:"",del:false},KN="",UC=0,TOAST=null,FIL="all",TD=new Date(2026,11,16);const uid=()=>"u"+(++UC),save=()=>{},closeSheet=()=>{},render=()=>{},drawCar=()=>{},toast=m=>{TOAST=m},gate=()=>false,$=i=>i=="k_n"?{value:KN}:undefined,td=()=>new Date(TD);const ${dayMs};
${q2Agenda.join("\n")}\n${normCSrc}\n${findCarSrc}\n${grab(q3c, /^const nextOcc=.*;$/m, "nextOcc")}\n${carSrc}\n${fisSrc}
const snap = () => JSON.parse(JSON.stringify(S));
const save1 = (state, id, nm) => { S = structuredClone(state); UC = 0; TOAST = null; CE = { id, n: "", del: false }; KN = nm; saveCar(); return TOAST === "Salvat" ? { state: snap() } : { err: TOAST } };
const del2 = (state, id) => { S = structuredClone(state); CE = { id, n: "", del: false }; KN = ""; delCar(); const first = snap(); delCar(); return { first, second: snap() } };
const fis = (state, y, m, d) => { S = structuredClone(state); UC = 0; TOAST = null; TD = new Date(y, m, d); fisPack(); return { state: snap(), toast: TOAST } };
return { save1, del2, fis };`)();
const carSt = { cars: [{ id: "c1", n: "Dacia" }, { id: "c2", n: "B 123 ABC" }], items: [
  { id: "i1", g: "auto", t: "itp", n: "Dacia", car: "c1", d: "2027-01-14", rep: 24 }, { id: "i2", g: "auto", t: "rca", n: "Dacia", car: "c1", d: "2027-02-14", rep: 12 },
  { id: "i3", g: "auto", t: "itp", n: "B 123 ABC", car: "c2", d: "2027-03-14", rep: 24 }, { id: "s1", g: "sub", t: "sub", n: "Netflix", p: 40, c: "m", d: "2026-12-21" }], zz: 1 };
const carSaves = [[carSt, "", "Logan"], [carSt, "", "  " + "x".repeat(40) + " "], [carSt, "", "   "], [carSt, "", "b123abc"], [carSt, "c1", "B-123-ABC"], [carSt, "c1", "Logan"], [carSt, "c1", "dacia"], [carSt, "nope", "Logan"],
  [carSt, "", "ȘTEFAN ț"], [carSt, "", "***"], [{ items: [], cars: [] }, "", "Logan"], [carSt, "c1", ""]];
const carDels = [[carSt, "c1"], [carSt, "c2"], [carSt, "nope"]];
const fisStates = [{ items: [] }, { items: [{ id: "x", g: "fis", t: "du", d: "2026-04-25" }, { id: "y", g: "per", t: "imp", d: "2026-04-25" }] }, { items: [{ g: "fis", t: "imp" }, { g: "fis", t: "du" }, { g: "fis", t: "imp2" }] }];
const fisDays = [[2026, 11, 16], [2026, 2, 31], [2026, 2, 30], [2026, 3, 26], [2026, 8, 30], [2027, 0, 1]];
writeFileSync(join(out, "car-cases.json"), JSON.stringify({
  saves: carSaves.map(([state, id, name]) => ({ in: state, id, name, ...cw.save1(state, id, name) })),
  dels: carDels.map(([state, id]) => ({ in: state, id, ...cw.del2(state, id) })),
  fis: fisStates.flatMap((state) => fisDays.map(([y, m, d]) => ({ in: state, today: `${y}-${String(m + 1).padStart(2, "0")}-${String(d).padStart(2, "0")}`, ...cw.fis(state, y, m, d) }))),
}));

// Banii (2d): rezultatele funcțiilor de mai sus pe stări de test; `total` lipsește când site-ul ar scrie NaN sau ar concatena text (sumă lipsă sau scrisă ca text la un abonament).
const mShift = (t, n) => shift(t, n);
const mItems = (t) => [
  { id: "a1", g: "sub", t: "sub", n: "Netflix", p: 40, c: "m", d: mShift(t, 5), ph: [{ d: mShift(t, -100), p: 35 }] },
  { id: "a2", g: "sub", t: "sub", n: "HBO Max", p: 30, c: "m", d: mShift(t, 35), ad: 15, ph: [{ d: mShift(t, -10), p: 30 }] },
  { id: "a3", g: "sub", t: "sub", n: "Spotify", p: 26, c: "m", d: mShift(t, 7), ph: [{ d: mShift(t, -400), p: 20 }] },
  { id: "a4", g: "sub", t: "sub", n: "iCloud", p: 120, c: "y", d: mShift(t, -100), ph: [] },
  { id: "a5", g: "sub", t: "sub", n: "Vodafone", p: 50, c: "m", d: "2026-01-31", ad: 31, ph: [{ d: "bad", p: 1 }] },
  { id: "a6", g: "sub", t: "sub", n: "World Class", p: 200, c: "y", d: mShift(t, 60), ph: [{ d: mShift(t, -30), p: 150 }, { d: mShift(t, -3), p: 250 }] },
  { id: "a7", g: "sub", t: "sub", n: "Foo", p: 10, c: "m", cat: "joc", d: mShift(t, 9) },
  { id: "a8", g: "sub", t: "sub", n: "Netflix extra", p: 8, c: "m", cat: "fac", d: mShift(t, 12) },
  { id: "a9", g: "sub", t: "sub", n: "Bar", p: 6, c: "m", cat: "nope", d: mShift(t, 13) },
  { id: "b1", g: "sub", t: "sub", n: "Ascuns", p: 99, c: "m", d: mShift(t, 3), ex: 1 },
  { id: "b2", g: "sub", t: "sub", n: "Disney EUR", p: 55.5, c: "m", cur: "EUR", d: mShift(t, 20) },
  { id: "f1", g: "fac", t: "cur", n: "Enel", p: 230, d: mShift(t, 3) },
  { id: "f2", g: "fac", t: "gaz", n: "", p: 80, d: mShift(t, -20), ad: 5 },
  { id: "f3", g: "fac", t: "xf", n: "Salubritate", p: 25.5, d: mShift(t, 8) },
  { id: "f4", g: "fac", t: "zzz", p: 12, d: mShift(t, 9) },
  { id: "f5", g: "fac", t: "cur", n: "Zero", p: 0, d: mShift(t, 9) },
  { id: "r1", g: "auto", t: "itp", n: "Dacia", p: 150, rep: 24, d: mShift(t, 40) },
  { id: "r2", g: "auto", t: "rca", n: "Dacia", p: 900, rep: 12, d: mShift(t, -30) },
  { id: "r3", g: "per", t: "ev", n: "Concert", p: 100, rep: 0, d: mShift(t, 14) },
  { id: "r4", g: "fis", t: "imp", n: "", p: "150", rep: "12", d: mShift(t, 120) },
  { id: "r5", g: "casa", t: "pad", n: "", p: 80, rep: 12, d: mShift(t, 200) },
  { id: "r6", g: "doc", t: "pas", n: "Ana", d: mShift(t, 30) },
];
const mEdge = (t) => [
  { id: "e1", g: "sub", t: "sub", n: "Gol", p: "", c: "m", d: mShift(t, 5) },
  { id: "e2", g: "sub", t: "sub", n: "Text", p: "abc", c: "y", d: mShift(t, 5) },
  { id: "e3", g: "sub", t: "sub", n: "Negativ", p: -5, c: "m", d: mShift(t, 5) },
  { id: "e4", g: "sub", t: "sub", n: "Zero", p: 0, d: mShift(t, 5) },
  { id: "e5", g: "sub", t: "sub", n: "Fara suma", d: mShift(t, 5) },
  { id: "e6", g: "sub", t: "sub", n: "Netflix", p: "15", c: "m", d: mShift(t, 6) },
  { id: "e7", g: "sub", t: "sub", n: "Euro", p: 10, c: "y", cur: "EUR", d: mShift(t, 7), ad: "5" },
  { id: "e8", g: "fac", t: "cur", n: "Text", p: "abc", d: mShift(t, 5) },
  { id: "e9", g: "fac", t: "gaz", p: -5, d: mShift(t, 5) },
  { id: "ea", g: "fac", t: "apa", n: "Text bun", p: "40", d: mShift(t, 5) },
  { id: "eb", g: "sub", t: "sub", n: "Data rea", p: 5, c: "m", d: "2026-02-30" },
  { id: "ec", g: "sub", t: "sub", n: "Fara data", p: 5, c: "m" },
  { id: "ed", g: "fac", t: "cur", n: "Data goala", p: 5, d: "" },
  { id: "ee", g: "auto", t: "rca", n: "Rep text", p: 100, rep: "abc", d: mShift(t, 5) },
  { id: "ef", g: "auto", t: "itp", n: "Rep negativ", p: 100, rep: -3, d: mShift(t, 5) },
  { id: "eg", g: "auto", t: "itp", n: "Rep fractie", p: 100, rep: 0.5, d: mShift(t, 5) },
  { id: "eh", g: "fis", t: "imp", n: "", p: 100, rep: 12, d: mShift(t, 5), ad: 31 },
  { id: "ei", g: "sub", t: "sub", n: "ȘALĂ ămax", p: 7, c: "m", d: mShift(t, 5) },
];
const mCats = ["Netflix", "HBO Max", "max", "maxim", "ămax", "maxă", "Prime Video", "Spotify", "iCloud", "Microsoft 365", "Office", "Orange", "Telekom", "Sala", "SALĂ", "ȘALĂ", "Fitness", "Medlife", "PlayStation Plus", "Libertatea", "Ziarul", "Altceva", "NETFLIX", "RCS & RDS", "rcs", "upc", "365", "x365", "", "1password"];
const moneyStates = [
  ...["2026-12-16", "2028-02-29", "2026-01-31"].map((t) => ({ today: t, state: { items: mItems(t) } })),
  ...["2026-12-16", "2028-02-29"].map((t) => ({ today: t, state: { items: [...mItems(t), ...mEdge(t)] } })),
  { today: "2026-12-16", state: { items: mEdge("2026-12-16") } },
  { today: "2026-12-16", state: { items: mCats.map((n, i) => ({ id: "n" + i, g: "sub", t: "sub", n, p: 10 + i, c: "m", d: mShift("2026-12-16", i) })) } },
  { today: "2026-12-16", state: { items: [{ id: "s1", g: "sub", t: "sub", n: "Netflix", p: 40, c: "m", d: "2026-12-20" }] } },
  { today: "2026-12-16", state: { items: [{ id: "s1", g: "fac", t: "cur", n: "Enel", p: 230, d: "2026-12-20" }] } },
  { today: "2026-12-16", state: { items: [{ id: "s1", g: "fac", t: "cur", n: "Enel", p: 0, d: "2026-12-20" }, { id: "s2", g: "per", t: "prog", d: "2026-12-20" }] } },
  { today: "2026-12-16", state: { items: [] } },
];
const mDate = (d) => d.getFullYear() + "-" + String(d.getMonth() + 1).padStart(2, "0") + "-" + String(d.getDate()).padStart(2, "0");
const moneyCases = moneyStates.map(({ today, state }) => {
  ag.setTD(D0(today)); ag.setS(structuredClone(state)); const S = ag.S;
  const md = ag.moneyData(), fc = ag.fcData();
  const total = md === "" ? null : (typeof md.tot === "number" && Number.isFinite(md.tot) ? { subs: md.ms, bills: Object.entries(md.by), total: md.tot, changes: md.ch.map((o) => [o.x.id, o.l.p, o.x.p]) } : undefined);
  return { today, state, catOf: S.items.map((x) => [x.id, ag.abCatOf(x)]), mo: S.items.map((x) => [x.id, ag.abMo(x)]),
    cats: ag.abData().map((c) => ({ k: c.k, v: c.v, pays: c.s.map((s) => ({ id: s.id, name: s.n ?? "", v: s.v, y: s.y, d: s.d ?? "" })) })), sum: ag.moneySum(), total,
    forecast: { tot: fc.tot, avg: fc.avg, months: fc.M.map((m) => ({ d: mDate(m.d), v: m.v, hv: m.v > fc.avg * 1.3, items: m.it.map(([x, v]) => [x.id, v]) })) } };
});
ag.setTD(D0("2026-12-16"));
const budIn = [null, { inc: 5000, fun: 300, zz: 1 }, { fun: 100 }];
const budRaws = ["", " ", "abc", "-5", "0", "0.4", "0.5", "1234.5", "99999999", "9999999", "9999999.4", "9999999.5", "1e3", "  250 ", "Infinity", ".5", "12abc"];
const budCases = budIn.flatMap((bud) => ["inc", "fun"].flatMap((key) => budRaws.map((raw) => { ag.setS({ items: [], bud: structuredClone(bud) }); ag.budSet(key, raw); return { bud, key, raw, out: ag.S.bud }; })));
const packIn = [[[], 150, 150, 120], [[50], 150, 150, 120], [[200], 150, 150, 120], [[60, 40], 150, 150, 120], [[80, 50, 50, 30, 20, 20, 10], 195, 195, 156], [[70, 65, 60, 55, 50, 45, 40, 35, 30, 25, 20, 15], 195, 195, 156],
  [[30, 30, 30, 30, 30, 30, 30, 30], 150, 150, 120], [[100, 100, 100], 150, 150, 120], [[5, 90], 120, 160, 96], [[40, 40], 100, 100, 1000]];
const packCases = packIn.map(([radii, cx, cy, lim]) => ({ radii, cx, cy, lim, out: ag.abPack(radii, cx, cy, lim) }));
writeFileSync(join(out, "money-cases.json"), JSON.stringify({ tyn: ag.TYN, cases: moneyCases, bud: budCases, pack: packCases }));

// Sincronizarea (3a): merge3, sbUp, sbCmp, realN și corpul real al lui sbPull din q7s.html; serverul, discul și ecranul sunt stubate.
const q7s = readFileSync(join(root, "src/parts/q7s.html"), "utf8");
const syncSrc = [...["sbBase", "sbKeep", "sbPlain", "sbJ", "SBPRIV", "SBLOC", "realN"].map((n) => grab(q7s, new RegExp(`^const ${n}=.*;$`, "m"), `${n} in q7s.html`)),
  grab(q7s, /^function merge3\(b,l,r\)\{[\s\S]*? return o\}$/m, "merge3"), slice(q7s, "async function sbPull(){", "const sbPush=writer", "sbPull")].join("\n");
const sy = new Function("fresh", "mig", `let S,BASE,ROW,NOWMS,SBQ=false,PUSH=false,STORED=false;const SY={},SBU={id:"u"},sbK=()=>"b",lsGet=()=>BASE,lsSet=(k,v)=>{BASE=v};
const Date={now:()=>NOWMS},store=()=>{STORED=true},theme=()=>{},uiApply=()=>{},soft=()=>{},sbPush=()=>{PUSH=true};
const SB={from:()=>({select:()=>({eq:()=>({maybeSingle:async()=>({data:ROW,error:null})})})})};
${syncSrc}
const pulled=async(local,base,rev,remote,now)=>{S=structuredClone(local);BASE=structuredClone(base);ROW={state:structuredClone(remote),rev};NOWMS=now;PUSH=STORED=false;SY.ok=undefined;
  await sbPull();if(SY.ok===false)throw new Error("sbPull a eșuat");return STORED?{state:sbPlain(S),base:BASE,push:PUSH}:null};
return {merge3,sbUp,sbCmp,realN,pulled};`)(fresh, mig);

const it = (id, o) => ({ id, g: "sub", t: "sub", n: id, p: 10, c: "m", d: "2026-12-20", ...o });
const A = it("a"), B = it("b"), C = it("c"), car = (id, n) => ({ id, n });
const acct = { p: "email", e: "ana@example.com", n: "", at: 1, v: true };
const syncBase = mig({ items: [A, B], cars: [car("k1", "Dacia")], tl: ["x"], acct, at: 100 });
const loc = (o) => ({ ...structuredClone(syncBase), at: 200, ...o });
const rem = (o) => { const s = structuredClone(syncBase); delete s.fam; return { ...s, at: 150, ...o }; };
const syncCases = [
  ["fără bază", null, loc({ items: [A] }), rem({ items: [B] })],
  ["fără bază, telefon gol", null, mig({ acct }), rem({})],
  ["adăugat aici", syncBase, loc({ items: [A, B, C] }), rem({})],
  ["adăugat dincolo", syncBase, loc({}), rem({ items: [A, B, C] })],
  ["adăugat în ambele", syncBase, loc({ items: [A, B, C] }), rem({ items: [A, B, it("d")] })],
  ["editat aici, șters dincolo", syncBase, loc({ items: [it("a", { p: 11 }), B] }), rem({ items: [B] })],
  ["șters aici, editat dincolo", syncBase, loc({ items: [B] }), rem({ items: [it("a", { p: 12 }), B] })],
  ["șters aici, neatins dincolo", syncBase, loc({ items: [B] }), rem({})],
  ["șters dincolo, neatins aici", syncBase, loc({}), rem({ items: [B] })],
  ["același termen editat în ambele", syncBase, loc({ items: [it("a", { p: 11 }), B] }), rem({ items: [it("a", { p: 12 }), B] })],
  ["mașini", syncBase, loc({ cars: [car("k1", "Dacia Logan"), car("k2", "Ford")] }), rem({ cars: [car("k1", "Dacia"), car("k3", "VW")] })],
  ["listă goală aici", syncBase, loc({ items: [] }), rem({ items: [A, B, C] })],
  ["listă fără id, schimbată aici", syncBase, loc({ tl: ["x", "y"] }), rem({})],
  ["listă fără id, schimbată dincolo", syncBase, loc({}), rem({ tl: ["z"] })],
  ["listă fără id, schimbată în ambele", syncBase, loc({ tl: ["y"] }), rem({ tl: ["z"] })],
  ["element fără id în listă", syncBase, loc({ items: [A, B, { n: "fără id" }] }), rem({ items: [A, B, C] })],
  ["cheie necunoscută doar pe server", syncBase, loc({ items: [A, B, C] }), rem({ xyz: { k: [1, 2] } })],
  ["cheie necunoscută ștearsă aici", { ...syncBase, xyz: 1 }, loc({}), rem({ xyz: 1 })],
  ["null față de lipsă", syncBase, loc({ ref: null }), rem({ nou: null })],
  ["fam și acct diferite", syncBase, loc({ fam: "COD-LOCAL", items: [A] }), rem({ fam: "COD-STRAIN", acct: { ...acct, e: "alt@example.com" } })],
  ["fam și acct, telefon fără schimbări", syncBase, loc({ fam: "COD-LOCAL" }), rem({ fam: "COD-STRAIN", acct: { ...acct, e: "alt@example.com" }, items: [A] })],
  ["fără cont pe telefon", syncBase, loc({ acct: null }), rem({})],
  ["doar ora și verificarea diferă", syncBase, loc({ at: 999, nl: 5 }), rem({ items: [A, B, C] })],
  ["nt și ui incomplete", syncBase, loc({}), rem({ nt: { d: 3 }, ui: { fs: "l" } })],
  ["nt și ui incomplete, cu schimbări", syncBase, loc({ items: [A] }), rem({ nt: { d: 3 }, ui: null })],
  ["server gol", syncBase, loc({ items: [A, B, C] }), {}],
  ["exemple", syncBase, loc({ items: [it("e", { ex: 1 }), it("f", { ex: 0 }), C] }), rem({ items: [it("g", { ex: true })] })],
];
const syncOut = [];
for (const [name, s, local, remote] of syncCases) {
  const base = s ? { rev: 3, s } : { rev: 0, s: null };
  const pulled = await sy.pulled(local, base, 4, remote, 1000);
  // o cheie dispărută din ambele părți rămâne `undefined` pe site până la următoarea încărcare, când `mig` pune implicita; Kotlin o pune pe loc
  pulled.state = mig(pulled.state);
  if (!pulled.push) pulled.base.s = mig(pulled.base.s);
  syncOut.push({ name, base, local, remote, rev: 4, now: 1000,
    merge: sy.merge3(structuredClone(s), structuredClone(local), structuredClone(remote)), up: sy.sbUp(local),
    sameBase: sy.sbCmp(local) === sy.sbCmp(s), sameRemote: sy.sbCmp(local) === sy.sbCmp(remote), real: [sy.realN(local), sy.realN(remote), sy.realN(s)],
    pulled });
}
const sameRev = await sy.pulled(syncCases[2][2], { rev: 3, s: syncBase }, 3, syncCases[2][3], 1000);
if (sameRev !== null) throw new Error("sbPull: rev neschimbat trebuia să nu atingă starea");
writeFileSync(join(out, "sync-cases.json"), JSON.stringify(syncOut));

// Memento-urile (3b): lanțul final `remPlan` (q7p, apoi învelitorile din q7x, q8a, q8b, q8c, q8e, q9w), `remDays` (q5c + q8a), `remAt`, `ntSet`, `pauseSet` și `remCheck` (q5c + q5f).
// can() e deschis (lansarea gratuită); SB=null, deci memento-urile probei Control (q8e, `PAYS()`) nu apar. Doar interfață, stubate: DOM-ul bannerului și animația lui (q8i).
const [q7p, q7x, q8c, q8e] = ["q7p", "q7x", "q8c", "q8e"].map((n) => readFileSync(join(root, `src/parts/${n}.html`), "utf8"));
const remSrc = [...["LOC", "td", "plus", "FMTC", "nice"].map((n) => grab(src, new RegExp(`^const ${n}=.*;$`, "m"), `${n} in q2.html`)), ...q2Agenda, lfc, ...q3aAgenda.slice(0, 4), ...q3cAgenda.slice(0, 5), q8aTyn,
  slice(q5c, "const HM=", ",EMRE", "HM q5c") + ";", grab(q5c, /^const ntH=.*;$/m, "ntH"), slice(q5c, "let RCUT=false;", "const dayW=", "remDays+remAt q5c"), slice(q5c, "function ntSet(k,v){", "/* ora memento-ului", "ntSet q5c"), slice(q5c, "function remCheck(){", "function pushBanner(", "remCheck q5c"),
  "function pushBanner(t,b){BAN=[t,b]}", slice(q5f, "const pb0=pushBanner;", "function nhAgo(", "istoric+pauză q5f"),
  slice(q7p, "function remPlan(){", "const remSync=", "remPlan q7p"), slice(q7x, "function wkPlan(){", "/* documente atașate", "wkPlan q7x"), a8Rules, grab(q8a, /^const MONL=.*;$/m, "MONL"), slice(q8a, "{const rd1=remDays;", "/* ---- prognoza", "remDays+remPlan q8a"),
  grab(q8a, /^function fcData\(\)\{[\s\S]*?return\{M,tot,avg\}\}$/m, "fcData"), grab(q8b, /^const remTagX=.*;$/m, "remTagX"), grab(q8b, /^const actCode=.*;$/m, "actCode"), from142(q8b, /^const firstRem=.*;$/m, "d=remDays(x).filter(k=>k>=0).sort((a,b)=>b-a)[0]||0;", "firstRem"), slice(q8b, "{const rp2=remPlan;", "/* memento de test", "remPlan q8b"),
  grab(q8c, /^const MR_ON=.*;$/m, "MR_ON"), slice(q8c, "function mrPlan(){", "{const nv4=", "mrPlan q8c"), slice(q8e, "{const rp4=remPlan;", "</script>", "remPlan reînnoire q8e"),
  grab(q8e, /^const PAYS=.*;$/m, "PAYS"), grab(q8e, /^const ACX=.*;$/m, "ACX"), slice(q8e, "{const rp5=remPlan;", "/* retragerea", "remPlan probă q8e"), w9Guide, grab(q9wU, /^const snzOn=.*;$/m, "snzOn"), slice(q9w, "{const rpS=remPlan;", "/* pe card", "remPlan q9w")].join("\n");
// O învelitoare nouă pe site trebuie să ajungă și aici: numărul atribuirilor e verificat, oricum ar fi scrise (`function`, săgeată, altă funcție).
for (const [fn, n] of [["remPlan", 7], ["remDays", 1], ["remCheck", 1]]) {
  const all = readFileSync(join(root, "src/build.sh"), "utf8").match(/^cat .*$/m)[0].match(/q\w+(?=\.html)/g).map((p) => readFileSync(join(root, `src/parts/${p}.html`), "utf8")).join("\n");
  const re = new RegExp(`\\b${fn}\\s*=(?!=)`, "g"), a = all.match(re)?.length, b = remSrc.match(re)?.length;
  if (a !== n || b !== n) throw new Error(`${fn}: ${a} învelitori pe site, ${b} în oracol, așteptam ${n}`);
}
const remEnv = (zone) => { process.env.TZ = zone; return new Function("mig", `const RealDate=globalThis.Date;let NOW=0;const Date=class extends RealDate{constructor(...a){if(a.length)super(...a);else super(NOW)}static now(){return NOW}};
const ${dayMs},WEB=true,SB=null,SBU=null,can=()=>true,gateGo=()=>false,render=()=>{},toast=()=>{},store=()=>{},save=()=>{SAVED=true},$=()=>null;let S,CNT=null,BAN=null,SAVED=false;
${remSrc}
const j=v=>JSON.parse(JSON.stringify(v)),set=(st,now,rules)=>{S=mig(structuredClone(st));NOW=+new RealDate(now);CNT=rules?{rules}:null;SAVED=false;BAN=null};
return {TYN,GUIDE0,plan:(st,now,rules)=>{set(st,now,rules);return remPlan().map(r=>[r.at,r.title,r.body,r.tag])},
days:(st,x,rules)=>{set(st,0,rules);return[remDays(x),RCUT]},first:(st,x,now)=>{set(st,now);return firstRem(x)??null},at:(st,ds,k)=>{set(st,0);return remAt(ds,k).toISOString()},
nt:(nt,k,v)=>{set({nt},0);S.nt=structuredClone(nt);ntSet(k,v);return SAVED?j(S.nt):null},
paused:(st,now)=>{set(st,now);return pauseOn()},pause:(st,until,now)=>{set(st,now);pauseSet(until===null?0:until);return SAVED?S.np:null},
banner:(st,now,rules)=>{set(st,now,rules);remCheck();return{nl:S.nl,nh:j(S.nh),ban:BAN}},
parity:(st,now)=>{set(st,now);return{title:S.items.map(x=>String(ttl(x)??"")),snoozed:S.items.map(snzOn),lead:S.items.map(x=>guideOf(x)?.lead??null),months:fcData().M.map(m=>[fmt(m.d),m.v])}}}`)(mig); };
const remCases = [], remNt = (o = {}) => ({ d: 7, h: "09:00", rep: false, n: 3, i: 7, day: false, wk: false, ...o });
const addRem = (name, zone, now, state, rules = null) => { const e = remEnv(zone); remCases.push({ name, zone, now: new Date(now).toISOString(), state, rules, plan: e.plan(state, now, rules) }); };
const remIt = (id, g, t, n, d, o = {}) => ({ id, g, t, n, d, ...o });
// toate grupurile, tipurile cu memento din timp și cu ghid, amânări, probe, buletin vechi, date stricate; `t` = ziua lui `now`
const remItems = (t) => [
  remIt("su00001", "sub", "sub", "Netflix", shift(t, 8), { p: 40, c: "m" }), remIt("su00002", "sub", "sub", "iCloud", shift(t, 40), { p: 1200.4, c: "y", tr: shift(t, 3) }), remIt("su00003", "sub", "sub", "Proba mâine", shift(t, 30), { p: 9, c: "m", tr: shift(t, 1) }),
  remIt("su00004", "sub", "sub", "Proba fără memento", shift(t, 9), { tr: shift(t, 5), mu: true, p: 17, c: "m" }), remIt("su00005", "sub", "sub", "Proba rea", shift(t, 90), { tr: "2027-02-30" }), remIt("su00006", "sub", "sub", "x".repeat(130), shift(t, 12), { p: 5, c: "m" }),
  remIt("fa00001", "fac", "cur", "Enel", shift(t, 8), { p: 230 }), remIt("fa00002", "fac", "gaz", "", shift(t, 3), { p: "80" }), remIt("fa00003", "fac", "xf", "Salubritate", shift(t, 7)), remIt("fa00004", "fac", "cur", "Trecut", shift(t, -2)),
  remIt("au00001", "auto", "rca", "Dacia", shift(t, 45), { rep: 12, p: 900 }), remIt("au00002", "auto", "itp", "Dacia", shift(t, 20)), remIt("au00003", "auto", "alt", "", shift(t, 25), { rd: "3" }), remIt("au00004", "auto", "rov", "Dacia", shift(t, 10), { rd: 0 }),
  remIt("do00001", "doc", "ci", "Ana", shift(t, 64), { old: true }), remIt("do00002", "doc", "pas", "", shift(t, 100)), remIt("do00003", "doc", "cb", "BT", shift(t, 33), { mu: true }),
  remIt("ca00001", "casa", "cen", "Apartament", shift(t, 24)), remIt("ca00002", "casa", "xc", "", shift(t, 9)), remIt("sa00001", "san", "den", "Ana", shift(t, 1)), remIt("fi00001", "fis", "du", "", shift(t, 35), { rep: 12, p: 100 }),
  remIt("pe00001", "per", "zi", "Ana", shift(t, 8), { auto: true, rep: 12 }), remIt("pe00002", "per", "prog", "", shift(t, 0)), remIt("pe00003", "per", "zzz", "", shift(t, 14)), remIt("pe00004", "per", "ev", "Concert", shift(t, 61), { rd: 300 }),
  remIt("sz00001", "fac", "net", "Digi", shift(t, 4), { snz: shift(t, 1) + "T15:00:00.000Z" }), remIt("sz00002", "per", "prog", "Amânare trecută", shift(t, 4), { snz: shift(t, -1) + "T15:00:00.000Z" }), remIt("sz00003", "per", "prog", "Pe zi", shift(t, 6), { snz: shift(t, 2) }), remIt("sz00004", "per", "prog", "Stricat", shift(t, 6), { snz: "mâine" }), remIt("sz00005", "per", "prog", "Mut", shift(t, 6), { snz: shift(t, 1) + "T12:00:00.000Z", mu: true }),
  remIt("ex00001", "fac", "cur", "Exemplu", shift(t, 8), { ex: 1 }), remIt("ba00001", "fac", "cur", "Fără dată", ""), remIt("ba00002", "fac", "cur", "Dată rea", "2027-02-30"), { id: "ba00003", g: "fac", t: "cur" },
];
// fără tipuri cu ghid: pentru schimbarea orei, unde diferențele voite de la site au cazurile lor
const remPlain = (t) => [remIt("p000001", "fac", "cur", "Enel", shift(t, 7)), remIt("p000002", "per", "prog", "Dentist", shift(t, 2)), remIt("p000003", "sub", "sub", "HBO", shift(t, 9), { p: 30, c: "m", tr: shift(t, 4) }), remIt("p000004", "san", "den", "", shift(t, 13)), remIt("p000005", "auto", "ulei", "Dacia", shift(t, 21)), remIt("p000006", "casa", "xc", "Coș", shift(t, 38), { rep: 12, p: 1500 })];
const remZones = ["Europe/Bucharest", "UTC", "America/New_York"], D16 = "2026-12-16", N16 = D16 + "T10:00:00";
const remNts = { "implicit": {}, "fără memento din timp": { smart: false }, "repetare": { rep: true }, "repetare și ziua termenului": { rep: true, n: 4, i: 2, day: true }, "repetare care nu încape": { rep: true, n: 10, i: 60 }, "repetare stricată": { rep: 1, n: "x", i: null }, "în ziua termenului": { d: 0, day: true }, "30 de zile, text": { d: "30" }, "zile stricate": { d: "abc" }, "zile uriașe": { d: 1e9 },
  "rezumat săptămânal": { wk: true }, "fără recapitulare": { mr: false }, "ora 07:30": { h: "07:30", wk: true }, "ora 23:45": { h: "23:45", wk: true, day: true }, "ora stricată": { h: "25:00", wk: true }, "test": { test: "2026-12-16T09:00:00.000Z" }, "test prea aproape": { test: "2026-12-16T08:00:20.000Z" }, "test stricat": { test: "azi" } };
for (const [k, o] of Object.entries(remNts)) for (const zone of k == "implicit" || k == "rezumat săptămânal" ? remZones : [remZones[0]]) for (const lang of k == "implicit" || k == "rezumat săptămânal" || k == "test" ? ["ro", "en"] : ["ro"]) addRem(`${k}, ${lang}, ${zone}`, zone, k.startsWith("test") ? "2026-12-16T08:00:00Z" : N16, { lang, nt: remNt(o), items: remItems(D16) });
addRem("nt lipsă", remZones[0], N16, { items: remItems(D16) }); addRem("stare goală", remZones[0], N16, {}); addRem("limbă necunoscută", remZones[0], N16, { lang: "fr", nt: remNt(), items: remPlain(D16) });
for (const np of [shift(D16, -1), D16, shift(D16, 3), shift(D16, 90), "2027-02-30", 5]) addRem(`pauză ${np}`, remZones[0], N16, { np, nt: remNt({ wk: true }), items: remItems(D16) });
for (const [k, r] of Object.entries({ "alte zile din timp": { early: { rca: 40, cen: "14", cur: 9, rov: 0, itp: "x" } }, "early listă": { early: [1] }, "early null": { early: null } })) addRem(`reguli: ${k}`, remZones[0], N16, { nt: remNt(), items: remItems(D16) }, r);
for (const [k, sub] of Object.entries({ "anual": { auto: true, pl: "y", ren: "2027-01-20" }, "lunar": { auto: true, pl: "m", ren: "2027-01-20" }, "oprit": { auto: false, pl: "y", ren: "2027-01-20" }, "dată rea": { auto: true, pl: "y", ren: "x" }, "prea aproape": { auto: true, pl: "y", ren: "2026-12-30" } })) for (const lang of k == "anual" ? ["ro", "en"] : ["ro"]) addRem(`Control ${k}, ${lang}`, remZones[0], N16, { lang, sub, nt: remNt(), items: remPlain(D16) });
// peste 200: probele nu se grupează, deci 120 de abonamente dau 240 de memento-uri
addRem("peste 200", remZones[0], N16, { nt: remNt(), items: Array.from({ length: 120 }, (_, i) => remIt("t" + i, "sub", "sub", "S" + i, shift(D16, 70), { tr: shift(D16, 3 + (i * 7) % 50) })) });
// termen adăugat prea aproape: programul refăcut de mai multe ori, singur și împreună cu alt termen la aceeași oră
for (const now of ["2027-01-10T10:00:00", "2027-01-13T08:58:00", "2027-01-13T08:59:00", "2027-01-13T08:59:30", "2027-01-13T10:00:00", "2027-01-19T10:00:00", "2027-01-20T08:00:00", "2027-01-20T10:00:00"]) for (const day of [false, true])
  addRem(`prea aproape ${now}${day ? ", și în ziua termenului" : ""}`, remZones[0], now, { nt: remNt({ day }), items: [remIt("la00001", "fac", "cur", "Enel", "2027-01-20"), remIt("la00002", "per", "prog", "Dentist", "2027-01-21"), remIt("la00003", "san", "den", "Ana", "2027-01-27")] });
// marja de 60 de secunde: luni, 1 februarie, la 09:00 cad rezumatul, proba, pregătirea RCA și memento-ul facturii; la exact 60 s nu mai vin, cu o secundă înainte vin
for (const now of ["2027-02-01T08:58:59", "2027-02-01T08:59:00"]) addRem(`marja ${now}`, remZones[0], now, { nt: remNt({ wk: true }), items: [remIt("ma00001", "fac", "cur", "Enel", "2027-02-08"), remIt("ma00002", "sub", "sub", "HBO", "2027-02-05", { p: 30, c: "m", tr: "2027-02-02" }), remIt("ma00003", "auto", "rca", "Dacia", "2027-02-22", { rd: 5 })] });
// schimbarea orei: în jurul ambelor schimbări, cu ore obișnuite, în golul de primăvară (03:30, New York 02:30) și în ora repetată toamna
for (const zone of remZones) for (const [d, h] of [["2027-03-13", "02:30"], ["2027-03-22", "09:00"], ["2027-03-27", "03:30"], ["2027-03-28", "03:30"], ["2027-10-25", "09:00"], ["2027-10-30", "03:30"], ["2027-10-31", "03:30"], ["2027-11-06", "01:30"]]) for (const at of ["T01:00:00", "T10:00:00"])
  addRem(`ora schimbată ${d}${at} ${h} ${zone}`, zone, d + at, { nt: remNt({ h, day: true, wk: true, mr: h == "09:00" }), items: remPlain(d) });
// numele lunilor, în ambele limbi, și buletinul vechi (3 august 2031)
for (let m = 1; m <= 12; m++) for (const lang of ["ro", "en"]) { const t = `2027-${String(m).padStart(2, "0")}-12`; addRem(`luna ${m}, ${lang}`, remZones[0], t + "T10:00:00", { lang, nt: remNt(), items: [remIt("lu00001", "sub", "sub", "HBO", t, { p: 1234.5, c: "m" }), remIt("lu00002", "per", "prog", "Dentist", shift(t, 10))] }); }
for (const now of ["2031-02-01T10:00:00", "2031-06-25T10:00:00"]) for (const lang of ["ro", "en"]) addRem(`buletin vechi ${now}, ${lang}`, remZones[0], now, { lang, nt: remNt(), items: [remIt("ci00001", "doc", "ci", "Ana", "2032-01-01", { old: true }), remIt("ci00002", "doc", "ci", "Mut", "", { old: true, mu: true }), remIt("ci00003", "doc", "ci", "Ion", "", { old: true })] });
// Diferențe voite de la site (aritmetica cu DAY milisecunde): aici stă rezultatul site-ului, RemindersTest spune ce dă aplicația.
const remOne = (g, t, n, d, h, o = {}, s = {}) => ({ nt: remNt({ h, mr: false, smart: false, ...o }), items: [remIt("abc1234", g, t, n, d)], ...s });
const remB = remZones[0];
addRem("DST pauză primăvara 00:30", remB, "2027-03-25T10:00:00", remOne("fac", "cur", "Enel", "2027-04-05", "00:30", { wk: true }, { np: "2027-03-28" }));
addRem("DST pauză primăvara 09:00", remB, "2027-03-25T10:00:00", remOne("fac", "cur", "Enel", "2027-04-05", "09:00", { wk: true }, { np: "2027-03-28" }));
addRem("DST pauză toamna 23:30", remB, "2027-10-28T10:00:00", remOne("fac", "cur", "Enel", "2027-11-07", "23:30", {}, { np: "2027-10-31" }));
addRem("DST pregătire RCA", remB, "2027-03-01T10:00:00", remOne("auto", "rca", "Dacia", "2027-04-10", "09:00", { d: 0 }));
addRem("DST pregătire RCA adăugat în ajun", remB, "2027-03-19T10:00:00", remOne("auto", "rca", "Dacia", "2027-04-10", "09:00", { d: 0 }));
addRem("DST săptămâna cu luni 29 martie", remB, "2027-03-20T10:00:00", remOne("fac", "cur", "Enel", "2027-03-29", "09:00", { d: 0, wk: true }));
// pregătirea reînnoirii, pentru toate tipurile cu ghid și fiecare termen din preajma ambelor schimbări: ziua în care o pune site-ul
const eB = remEnv(remB), remLeads = Object.fromEntries(Object.entries(eB.GUIDE0).map(([t, gd]) => [t, { lead: gd.lead, days: [["2027-03-22", 90], ["2027-10-25", 90]].map(([from, n]) => Array.from({ length: n }, (_, i) => {
  const due = shift(from, i), l = eB.plan({ nt: remNt({ d: 0, smart: false, mr: false }), items: [remIt("abc1234", "doc", t, "", due)] }, shift(due, -gd.lead - 5) + "T10:00:00").filter((r) => r[3].startsWith("lt-rn-"));
  if (l.length !== 1) throw new Error("pregătire " + t + " " + due); const d = new Date(l[0][0]); if (d.getHours() !== 9) throw new Error("ora " + l[0][0]); return [due, mDate(d)]; })).flat() }]));
const rdItems = [null, {}, { t: "rca" }, { t: "rca", rd: 10 }, { t: "rca", rd: "" }, { t: "rca", rd: null }, { t: "rca", rd: "abc" }, { t: "rca", rd: "40" }, { t: "cur", rd: -3 }, { t: "cur", rd: 400 }, { t: "cur", rd: 2.5 }, { t: "ci" }, { t: "pad" }];
const rdNts = [{}, { d: 30 }, { d: 45 }, { d: "" }, { d: -4 }, { d: 6.5 }, { smart: false }, { smart: null }, { rep: true }, { rep: true, n: 1, i: 0 }, { rep: true, n: 99, i: 1, d: 60 }, { rep: true, n: "4", i: "10", d: 35 }, { day: true }, { d: 0, day: true, rep: true }, { rep: true, n: 2.5, i: 3.5 }];
const remDaysOut = rdNts.flatMap((o) => rdItems.map((item) => ({ nt: remNt(o), item, out: eB.days({ nt: remNt(o) }, item) })));
const remAtOut = remZones.flatMap((zone) => { const e = remEnv(zone); return ["2027-03-14", "2027-03-28", "2027-03-29", "2027-10-31", "2027-11-07", "2028-02-29"].flatMap((due) => ["00:00", "01:30", "02:30", "03:30", "09:00", "23:55", "bad"].flatMap((h) => [0, 1, 365].map((k) => ({ zone, due, h, k, out: e.at({ nt: remNt({ h }) }, due, k) })))); });
process.env.TZ = remB;
const remSetOut = [{}, { rep: true, day: true, wk: true, zz: 1 }].flatMap((o) => [["rep", ""], ["day", ""], ["wk", ""], ...["0", "7", "7.5", "-3", "999", "", "abc", " 12 "].map((v) => ["d", v]), ...["08:05", "24:00", "9:00", "", "23:59"].map((v) => ["h", v]), ...["2", "1", "10", "11", "", "x", "3.4"].flatMap((v) => [["n", v], ["i", v]]), ["i", "61"], ["zz", "1"], ["smart", "1"]].map(([k, v]) => ({ nt: remNt(o), k, v, out: eB.nt(remNt(o), k, v) })));
const remPauseOut = ["", "2026-12-20", "2026-12-16", "2026-12-15", "2026-02-30", null].flatMap((np) => [N16, "2026-12-16T00:00:00", "2026-12-20T23:59:00", "2026-12-21T00:00:00"].map((now) => ({ np, today: now.slice(0, 10), paused: eB.paused({ np }, now), set: [null, "2026-12-15", "2026-12-16", "2026-12-20", "2026-12-21", "2027-06-01"].map((u) => [u, eB.pause({ np }, u, now)]) })));
const ban = (o = {}) => ({ onb: true, nt: remNt({ day: true }), items: remItems(D16), ...o }), nowMs = +new Date(N16), nh60 = Array.from({ length: 60 }, (_, i) => ({ t: "T" + i, b: "B" + i, ts: i }));
const banIn = [[ban()], [ban({ lang: "en" })], [ban({ onb: false })], [ban({ onb: false, np: "2026-12-20" })], [ban({ np: "2026-12-16" })], [ban({ np: "2026-12-15" })], [ban({ items: [] })], [ban({ nh: nh60 })], [ban({ nh: "x" })], [ban({ nl: nowMs })], [ban({ nl: nowMs - 3600e3 })], [ban({ nl: nowMs - 3600e3 - 1 })], [ban({ nl: "x" })], [ban({ nt: remNt({ smart: false }) })],
  ...[["2026-12-14", 1], ["2026-12-16", 0], ["2026-12-17", 1], ["2026-12-23", 7]].map(([d, k]) => [ban({ nt: remNt({ d: k, day: true }), items: [remIt("b1", "fac", "cur", "Enel", d)] })]), [ban({ items: [remIt("b1", "fac", "cur", "Enel", "2026-12-23"), remIt("b2", "sub", "sub", "y".repeat(100), "2026-12-22")] })], [ban({ items: [remIt("b1", "fac", "cur", "Mut", "2026-12-23", { mu: true })] })], [ban({ nh: nh60.slice(0, 2), items: [remIt("b1", "fac", "cur", "Mut", "2026-12-22", { mu: true }), remIt("b2", "fac", "cur", "Enel", "2026-12-23")] })],
  [ban({ items: [remIt("b1", "fac", "cur", "Enel", "2027-03-28")], nt: remNt({ d: 0, h: "03:30" }) }), "2027-03-28T04:29:00"], [ban({ items: [remIt("b1", "fac", "cur", "Enel", "2027-03-28")], nt: remNt({ d: 0, h: "03:30" }) }), "2027-03-28T04:30:00"], [ban({ items: [remIt("b1", "auto", "rca", "Dacia", "2027-01-25")] }), N16, { early: { rca: 40 } }]];
const remBanOut = banIn.map(([state, now = N16, rules = null]) => ({ state, now: new Date(now).toISOString(), rules, out: eB.banner(state, now, rules) }));
const remParity = remZones.flatMap((zone) => { const e = remEnv(zone); return [N16, "2027-03-28T10:00:00", "2028-02-29T23:30:00"].map((now) => { const items = remItems(now.slice(0, 10)).filter((x) => !x.ex); return { zone, now: new Date(now).toISOString(), items, ...e.parity({ items }, now) }; }); });
// primul memento care mai poate veni (1.42): RCA (și cu 30 de zile înainte) și o factură, cu setări diferite, în jurul fiecărei ore de memento
const remFirst = remZones.slice(0, 2).flatMap((zone) => { const e = remEnv(zone); return [{}, { d: 0 }, { d: 45 }, { smart: false }, { rep: true, day: true }, { h: "00:00", day: true }, { h: "03:30", day: true }].flatMap((o) => ["2027-01-09", "2027-03-28", "2027-04-10", ""].flatMap((d) => ["rca", "cur"].flatMap((t) =>
  ["2026-12-16T10:00:00", "2026-12-10T08:59:59", "2026-12-10T09:00:00", "2027-01-02T09:00:00", "2027-01-08T23:00:00", "2027-01-09T09:00:00", "2027-03-28T00:30:00", "2027-03-28T04:30:00", "2027-04-09T12:00:00", "2027-05-01T00:00:00"].map((now) => { const item = { t, d }, nt = remNt(o); return { zone, nt, item, now: new Date(now).toISOString(), out: e.first({ nt }, item, now) }; })))); });
process.env.TZ = remB;
writeFileSync(join(out, "reminder-cases.json"), JSON.stringify({ tyn: eB.TYN, first: remFirst, plan: remCases, leads: remLeads, days: remDaysOut, at: remAtOut, set: remSetOut, pause: remPauseOut, banner: remBanOut, parity: remParity }));

// Mesajele partajate (3c): `ltParse` cu `ltDate`, `ltAmount`, `LKW` și `LSUB` (q9x), cu ziua de azi fixată.
const q9x = readFileSync(join(root, "src/parts/q9x.html"), "utf8");
{ const all = readFileSync(join(root, "src/build.sh"), "utf8").match(/^cat .*$/m)[0].match(/q\w+(?=\.html)/g).map((p) => readFileSync(join(root, `src/parts/${p}.html`), "utf8")).join("\n");
  for (const n of ["ltParse", "ltDate", "ltAmount", "LKW", "LSUB"]) if (all.match(new RegExp(`function ${n}\\(|\\b${n}(\\.\\w+\\(|\\[[^\\]]*\\])?\\s*=(?!=)|\\b${n}\\.(push|unshift|splice)\\(`, "g"))?.length !== 1) throw new Error(`${n}: altă definiție pe site, oracolul o ia doar pe cea din q9x`); }
const inbox = new Function(`const RealDate=globalThis.Date;let NOW=0;const Date=class extends RealDate{constructor(...a){if(a.length)super(...a);else super(NOW)}};
const TYN={},${dayMs};${["td", "plus"].map((n) => grab(src, new RegExp(`^const ${n}=.*;$`, "m"), `${n} in q2.html`)).join("\n")}\n${q2Agenda.join("\n")}\n${lfc}\n${q3cAgenda[1]}
${slice(q9x, "const LMO=", "let LIB=", "ltParse q9x")}
return (raw,today)=>{NOW=+new RealDate(today+"T12:00:00");return ltParse(raw)}`)();
const ibTexts = [
  "", " ", "\n\n", "ok", "Salut!", "👍", "Factura Enel, total de plată 214,37 lei, scadentă 15.12.2026", "Factura dvs. ENGIE nr. 12345678 din 03.12.2026 in valoare de 1.234,56 RON este scadenta la 28.12.2026",
  "Digi: factura din luna decembrie, 45 lei, se poate plati pana la 5 ianuarie", "Vodafone: ai de plată 62.50 lei până pe 20/12/2026.\nDetalii: https://www.vodafone.ro/factura?id=12&x=ă#a", "Factura e-on energie 120 lei\n30-12-2026", "EON 99,9 lei 2026-12-31", "Apa Nova: 88 lei, scadent 24.12.2026", "Apavital 88 lei",
  "Chiria pe ianuarie: 1.500 lei, termen 5.01.2027", "chirie 1500 ron", "Întreținere 350 lei, bloc A, până la 25 dec", "plata întreținere 350 lei", "Asociația de proprietari: 410 lei", "Asociaţia de proprietari: 410 lei", "Rata la internet 30 lei", "Hidroelectrica: total 1 234,5 lei; TVA 200 lei",
  "Abonamentul tău Netflix se reînnoiește pe 3 ianuarie 2027. Preț: 55,99 lei", "Your Spotify Premium subscription renews on 2027-01-15. Total: 26.99 RON", "netflix", "HBO MAX 29,99 lei anual", "Disney+ 40 lei pe an", "Disney 40 lei", "apple music 23 lei", "Your yearly Google One plan, due 01/02/2027", "annual ICLOUD+ 2027-02-01", "maximum 40 lei", "Max. 40 lei", "YouTube Premium 29 ron/luna", "Microsoft 365", "canvas", "amazon prime video",
  "RCA Dacia expiră pe 14.02.2027", "Polița dvs. RCA nr. RO/12/A3 pentru B 123 ABC este valabilă de la 15.02.2026 până la 14.02.2027. Prima: 987,00 lei", "ITP valabil până la 03/2027", "ITP 10.03.2027", "Inspecția tehnică periodică expiră la 10 martie", "Inspecţia tehnică expiră la 10 martie", "inspectia tehnica: 10 martie 2027", "Rovinieta expiră 1 mai", "ROVINETA 28 euro, 1 mai 2027", "Rovinietă B123ABC valabilă 12 luni",
  "Pașaportul expiră pe 9 septembrie 2031", "Paşaport 9.9.2031", "pasaport", "Cartea de identitate expiră la 01.01.2028", "carte de identitate", "buletin 2 feb 2027", "Permisul de conducere e valabil până la 11 noiembrie 2029", "Permis conducere", "Impozit pe clădire 230 lei, 31 martie", "Declarația unică: termen 25 mai", "Declaratia unica 212, termen 25.05.2027", "PAD: asigurarea locuinței expiră 7.7.2027", "asigurarea locuintei", "Programare stomatolog 18.12.2026 ora 14:30", "Dentist appointment, 12/01/2027", "Analize la Synevo pe 22 decembrie, 08:30",
  "Ziua lui Andrei e pe 12 martie", "Ziua Mariei: 1 februarie", "ziua ei Ioana 3.4", "Ziua lui Ștefan 27 dec", "Ziua lui Ştefan 27 dec", "Ziua de Paște 2.05.2027", "Ziua De Naștere a Anei 3 mai", "Ziua de naștere a lui Mihai, 3 mai", "Zi de nastere pentru Ana 30.11", "aniversare Elena și Ion 5 iunie", "Aniversarea lui Vlad 5 iunie 2027", "ZIUA LUI ION 4 mai", "Ziua   lui   Ăla 5 mai", "Ziua în care Ion vine", "Ziua Cu soare", "Ziua luiAna", "azi e ziua Mea",
  "Întâlnire la bancă\nmarți 22.12.2026", "\n \nab\n  Ședință cu părinții  \n12 ianuarie", "https://exemplu.ro/pagina?x=1", "https://exemplu.ro/a\nConcert Subcarpați 14 februarie 2027", "http://a.ro\thttps://b.ro 1.2.2027", "Https://A.RO titlu", "vezi (https://exemplu.ro/x).", "https://exemplu.ro/" + "a".repeat(400), "x".repeat(100), "😀".repeat(40) + " text", "Bon fiscal 12,30", "Reuniune\r\n5 mai\r\n", "\u00a0\u2003Titlu cu spații\u00a0\ufeff", "Titlu\u2028rând 2",
  // sume
  ...["1 lei", "0 lei", "0,00 lei", "1.000 lei", "1,000 lei", "1.000,5 lei", "1,000.55 lei", "12 345,67 lei", "12\u00a0345,67\u00a0lei", "1 234 567 lei", "999999 lei", "999999,99 lei", "1000000 lei", "1.234 567,50 lei", "1.234.56 lei", "12.3456 lei", "1234,567 lei", "1234.5678 lei", "12,3 LEI", "45lei", "45 Lei.", "45 leiv", "45 leiă", "45 ron", "45 RONI", "-45 lei", "a45 lei", "1,2,3 lei", "007 lei", "1234 567 lei", "1 23 456 lei", "0,005 lei", "1.005 lei", "33,335 lei", "Preț 10 lei, transport 5 lei, total 15 lei", "TOTAL: 15 lei (10 lei + 5 lei)", "10 lei 20 lei de plată 30 lei", "suma 5 lei, valoare 6 lei", "sumă", "cost 7 lei/8 lei", "preţ 9 lei 12 lei", "PREȚ 9 lei 12 lei", "٤٥ lei", "４５ lei", "1. 000 lei", "100\nlei", "9".repeat(320) + " lei"].map((s) => "Bon " + s),
  // date
  ...["15.12.2026", "15-12-2026", "15/12/2026", "15.12-2026", "15.12.26", "5.1.27", "15.12.126", "15.12.0026", "15.12.2026.", "15.12.20261", "a15.12.2026", "ă15.12.2026", "31.11.2026", "31.02.2027", "29.02.2027", "29.02.2028", "0.12.2026", "12.0.2026", "12.13.2026", "2026-12-15", "2026-2-5", "2026-13-01", "2026-02-29", "0050-05-05", "1999-12-31", "12026-12-15", "2026-12-15T10:00", "15 dec", "15 DEC", "15 Decembrie 2026", "15 decembrie, 2026", "15dec 2026", "15 dec. 2026", "15 dec.2026", "15  \u00a0 decembrie\u00a02026", "15 december 2026", "15 Jan 2027", "15 ian 2027", "3 martie", "1 marți", "5 mais", "7 noiembrie", "7 noi oameni", "7 octombrie 20261", "31 nov", "0 mai", "30 iunie 0012", "115 mai", "1 mai 2 mai 3 mai", "2 august 2027 sau 1 iulie", "29 februarie", "29 feb 2028", "28 februarie", "29 februarie 2027", "1 decembrie", "2 dec", "16 dec", "30 noiembrie", "5 IUNĂ", "4 mAi", "٣ mai", "15.12.2026 și 2027-01-02 și 3 martie", "3 martie, 2027-01-02, 15.12.2026", "emisă 01.12.2026, scadentă 15.12.2026", "emisă 01.12.2026, 20.12.2026 data scadenței", "01.12.2026 due 05.12.2026", "Valabil 01.12.2026 - 31.12.2026", "10.12.2026 până la 11.12.2026", "10.12.2026 pana pe 11.12.2026", "10.12.2026 PÂNĂ ÎN 11.12.2026", "10.12.2026 până in 11.12.2026", "termen: 1 ian", "data limită 7.1.2027, emis 2.1.2027", "10.12.2026 scadent 12.12.2026 x", "192.168.1.10"].map((s) => "Concert " + s),
  // tăierea la 4000 de caractere: data și suma de după nu se văd, cele de la limită se taie
  "a ".repeat(1995) + "15.12.2026", "a ".repeat(2000) + "15.12.2026 40 lei", "https://e.ro/" + "ab ".repeat(1400) + "RCA",
];
// fiecare cuvânt din LKW și LSUB, cu vecinii care schimbă `\b`, cu majuscule și cu fiecare fel de diacritice
const ibWords = ["enel", "eon", "e-on", "electrica", "ppc", "hidroelectrica", "energie electrică", "curent electric", "cez", "engie", "gaz natural", "distrigaz", "gaz", "apa nova", "apavital", "compania de apă", "apă canal", "apa canal", "apă", "apa", "digi", "rcs", "rds", "orange", "vodafone", "telekom", "internet", "cablu", "tv", "chirie", "chiria", "întreținere", "asociația de proprietari", "rca", "itp", "inspecția tehnică", "rovinietă", "rovineta", "pașaport", "buletin", "carte de identitate", "cartea de identitate", "permis de conducere", "permisul de conducere", "impozit", "declarația unică", "pad", "asigurarea locuinței", "stomatolog", "dentist", "analize", "zi de naștere", "ziua de naștere", "aniversare",
  "netflix", "spotify", "hbo", "max", "disney", "disney+", "youtube premium", "apple music", "apple tv", "apple one", "icloud", "google one", "amazon prime", "prime video", "voyo", "skyshowtime", "chatgpt", "microsoft 365", "xbox", "playstation", "canva", "dropbox", "deezer", "audible", "storytel"];
const ibForms = [(w) => w, (w) => w.toUpperCase(), (w) => w.replace(/ș/g, "ş").replace(/ț/g, "ţ"), (w) => w.normalize("NFD"), (w) => w.normalize("NFD").replace(/[\u0300-\u036f]/g, ""), (w) => w.replace(/ /g, "  "), (w) => w.replace(/k/g, "\u212a").replace(/s/g, "\u017f").replace(/i/g, "\u0131"), (w) => w + "x", (w) => w + "ă", (w) => "x" + w, (w) => "ă" + w, (w) => "_" + w + "_", (w) => `(${w}!)`];
for (const w of ibWords) ibTexts.push(...new Set(ibForms.map((f) => f(w))));
// amestecuri de bucăți, mereu aceleași (generator cu sămânță fixă)
const ibBits = [...ibWords.filter((_, i) => i % 3 == 0), "Factura", "total", "de plată", "suma", "valoare", "preț", "scadent", "până la", "expiră", "valabil", "termen", "due", "ziua", "Ziua lui", "Ziua", "lui Ion", "pentru Maria", "ei Ana", "Ștefan", "anual", "pe an", "yearly", "15.12.2026", "3/1/27", "2027-02-29", "2027-03-01", "29 februarie", "1 mai", "12 nov. 2026", "31 ian 2027", "40 lei", "1.234,5 lei", "99 ron", "12 345 lei", "7,5", "https://a.ro/x", "\n", "\n", ",", ".", " - "];
let ibSeed = 20261225; const ibRnd = (n) => (ibSeed = (ibSeed * 1103515245 + 12345) % 2147483648) % 9973 % n;
for (let i = 0; i < 700; i++) ibTexts.push(Array.from({ length: 2 + ibRnd(9) }, () => ibBits[ibRnd(ibBits.length)]).join([" ", " ", " ", "", "\n"][ibRnd(5)]));
const ibYears = ["2026-12-31", "2027-01-01", "2027-03-15", "2027-03-16", "2027-03-17", "2028-02-29", "2028-03-15", "2028-03-16"], ibDates = ["31 decembrie", "16 decembrie", "15 decembrie", "1 ianuarie", "28 februarie", "29 februarie", "1 martie", "2 martie", "Netflix", "Netflix 29 feb"];
writeFileSync(join(out, "inbox-cases.json"), JSON.stringify([...ibTexts.map((t) => [TODAY, t]), ...ibYears.flatMap((d) => ibDates.map((t) => [d, t]))].map(([today, text]) => ({ today, text, out: inbox(text, today) }))));

// „Adaugă din text” (4c): `qaGo` cu `qaParse`, `qaDate`, `QK` și `dia` (q3c), cu ziua de azi fixată; `cur` e ciorna pe care o primește formularul.
{ const all = readFileSync(join(root, "src/build.sh"), "utf8").match(/^cat .*$/m)[0].match(/q\w+(?=\.html)/g).map((p) => readFileSync(join(root, `src/parts/${p}.html`), "utf8")).join("\n");
  for (const n of ["dia", "QK", "qaDate", "qaParse", "qaGo"]) if (all.match(new RegExp(`function ${n}\\(|\\b${n}(\\[[^\\]]*\\])?\\s*=(?![=>])|\\b${n}\\.(push|unshift|splice)\\(`, "g"))?.length !== 1) throw new Error(`${n}: altă definiție pe site, oracolul o ia doar pe cea din q3c`); }
const quick = new Function(`const RealDate=globalThis.Date;let NOW=0,S={},cur,TEXT,TOAST;const Date=class extends RealDate{constructor(...a){if(a.length)super(...a);else super(NOW)}};
const ${dayMs},can=()=>true,gate=()=>false,drawItem=()=>{},toast=m=>{TOAST=m},$=()=>({value:TEXT});const ${grab(q3a, /\bMON=\[[^\]]*\]/, "MON")};
${["td", "plus"].map((n) => grab(src, new RegExp(`^const ${n}=.*;$`, "m"), `${n} in q2.html`)).join("\n")}\n${q2Agenda.join("\n")}\n${q3aAgenda.slice(0, 3).join("\n")}\n${q3cAgenda.slice(0, 5).join("\n")}\n${q8aTypes}
${slice(q3c, "const dia=", "function qaBox(){", "qaParse q3c")}\n${slice(q3c, "function qaGo(){", "/* ---- documente atașate", "qaGo q3c")}
return (text,today)=>{NOW=+new RealDate(today+"T12:00:00");cur=null;TOAST=null;TEXT=text;qaGo();return {cur,toast:TOAST}}`)();
const qaToday = "2027-01-01";
const qaWords = ["rca", "itp", "rovinieta", "rovinietă", "schimb ulei", "schimb de ulei", "schimbul de ulei", "ulei", "revizie", "revizia", "abonament mobil", "abonament telefon", "vodafone", "telekom", "curent", "enel", "electrica", "eon", "e.on", "e-on", "hidroelectrica", "ppc", "gaz", "gazul", "engie", "apa", "apă", "apa nova", "internet", "digi", "rcs", "tv", "chirie", "chiria", "întreținere", "netflix", "spotify", "hbo", "max", "disney", "youtube", "icloud", "google one", "prime video", "sala", "sală", "abonament", "centrala", "instalația de gaz", "instalatie de gaz", "pad", "coș de fum", "coșul de fum", "aer condiționat", "impozit", "declarația unică", "pașaport", "buletin", "carte de identitate", "cartea de identitate", "permis", "card", "cardul", "dentist", "stomatolog", "analize", "oftalmolog", "vaccin", "deparazitare", "veterinar", "onomastica", "ziua lui", "ziua ei", "ziua", "zi de naștere", "la mulți ani", "aniversare", "concert", "spectacol", "meci", "festival", "programare", "doctor"];
const qaDates = ["azi", "mâine", "maine", "MÂINE", "poimâine", "poimaine", "mainea", "peste 1 zi", "peste 3 zile", "in 10 zile", "în 2 săptămâni", "in 1 saptamana", "peste o luna", "in 1 luna", "in 2 luni", "în 2 luni", "peste 14 luni", "in 999 luni", "in 1 an", "peste 4 ani", "in 1000 zile", "in 0 zile", "in  2   luni", "in 2 lunile",
  ...["ianuarie", "februarie", "martie", "aprilie", "mai", "iunie", "iulie", "august", "septembrie", "octombrie", "noiembrie", "decembrie", "ian", "feb", "mar", "apr", "iun", "iul", "aug", "sept", "sep", "oct", "noi", "nov", "dec"].map((m) => "12 " + m),
  "1 ianuarie", "31 decembrie", "31 dec.", "31 dec 2026", "31 dec. 2026", "12martie", "12 MARTIE", "12 marti", "12 march", "112 martie", "12 martie 27", "12 martie 2028", "12 martie 20281", "12 martie 0050", "12 martie 0999", "0 mai", "32 mai", "31 aprilie", "29 februarie", "29 feb 2027", "29 feb 2028", "30 februarie", "29 februarie 2100", "29.2", "29.02.2027", "29.02.2028", "12.03", "12/3", "12-3", "1.1", "31.12", "12.03.27", "12/03/2027", "12.3-28", "12.03.203", "12.13", "0.5", "40.5", "3.14", "12.03.2027.", "a12.03", "12.03.2027 ora 10", "ă12.03", "12 martie sau 5 mai", "5.6 și 7 august", "azi sau maine", "maine 12 martie", "2027-03-12", "12 . 03"];
const qaPrices = ["450 lei", "450lei", "450 LEI", "450 ron", "45,5 lei", "45.50 lei", "45,505 lei", "0 lei", "0,00 ron", "1.500 lei", "1500 lei", "1 500 lei", "1.500,50 lei", "-5 lei", "450  lei", "450 leiX", "450 leiă", "450 lei.", "450", "20 euro", "10 lei 20 lei", "5 ron si 7 lei", "suma 007 lei", "999999999 lei", "12,5"];
const qaTexts = ["", " ", "\n\t", "ok", ".", "- , ;", "👍", "RCA 12 martie 450 lei", "rca", "RCA Logan B 123 ABC 12 martie 2027 450 lei", "ITP Dacia, peste 3 luni", "ziua lui Andrei 12 martie", "Ziua Mariei pe 5 mai", "ziua ei Ioana 3.4", "dentist maine", "Dentist pentru Ana, 20 februarie, 300 lei", "netflix 55,99 lei 3 ianuarie", "Netflix", "abonament sala 150 lei 1 februarie", "chirie 1500 lei 5 februarie", "curent Enel 230,45 lei 20 ian", "factura gaz 99 lei", "impozit casă 31 martie 230 lei", "pașaport Ana 9 septembrie 2031", "paşaport Ana 9 septembrie 2031", "declaraţia unică 25 mai", "declarația unică 25 mai", "ÎNTREȚINERE 350 LEI 25 IANUARIE", "întreţinere 350 lei", "card BT 01.06.2028", "concert Subcarpați 14 februarie", "programare la bancă azi", "la bunici maine", "La la la maine", "de pentru Ana", "pe 12 martie", "pentru lui Ion", "PENTRU Ana", "Casco 12 martie 1200 lei", "RCA 12 martie 2500 lei", "RCA 450 lei 12 martie", "RCA 12.03 450 lei", "RCA 12.03.450 lei", "plătit 100 lei, rest 250 lei pe 15 ianuarie", "avans 200 ron 10 ianuarie, rest 5 februarie 300 ron", "max 40 lei", "maxim", "gazon", "apartament", "é rca é", "érca", "rcaé", "rca_1", "_rca", "ştiri", "ăsta", "ßeta 5 mai", "ŉa", "İstanbul 12 martie 450 lei", "İİİ rca", "😀 petrecere 5 mai", "x".repeat(150), "x".repeat(110) + " 12 martie", "x".repeat(116) + " rca", "y".repeat(39) + "😀 z", "cuvinte ".repeat(8), "  spații\u00a0multe \u2003 aici\ufeff ", "linie\nnouă 5 mai", "–Ana–", "-- RCA --", "RCA:", "Ana; 5 mai; 20 lei;", "rau\u0301 5 mai", "pas\u0327aport", "ziua", "12 martie", "450 lei", "٣ mai", "४५ lei", "ſala", "\u212aei Ana", "ei Ana", "LUI  Ion", "peste 2 zile rca 12 martie", "K 5 mai"];
for (const w of qaWords) qaTexts.push(...new Set([w, w.toUpperCase(), w.replace(/ș/g, "ş").replace(/ț/g, "ţ"), w.normalize("NFD").replace(/[\u0300-\u036f]/g, ""), w + "x", "x" + w, "ă" + w, `(${w}!) Ana`, `Ana ${w} 5 mai 40 lei`]));
qaTexts.push(...qaDates.flatMap((d) => [d, "Vizita " + d, `RCA ${d} 450 lei`]), ...qaPrices.flatMap((p) => [p, `Bon ${p} 5 mai`, `Bon 5 mai ${p}`]));
const qaBits = [...qaWords.filter((_, i) => i % 2 == 0), ...qaDates.filter((_, i) => i % 3 == 0), ...qaPrices.filter((_, i) => i % 2 == 0), "pe", "la", "de", "pentru", "lui", "Ana", "Ștefan", "ţară", ",", ".", "-", "–", ":", "ora 14:30"];
for (let i = 0; i < 400; i++) qaTexts.push(Array.from({ length: 2 + ibRnd(6) }, () => qaBits[ibRnd(qaBits.length)]).join([" ", " ", " ", "", "  "][ibRnd(5)]));
const qaDays = ["2026-12-31", "2027-01-31", "2027-02-28", "2027-03-12", "2027-03-13", "2027-08-31", "2028-02-28", "2028-02-29", "2028-03-01", "2096-03-01", "2027-03-28", "2027-10-31"], qaRel = ["azi", "maine", "poimaine", "peste 30 zile", "in 2 saptamani", "in 1 luna", "in 2 luni", "in 12 luni", "in 1 an", "in 4 ani", "12 martie", "29 februarie", "28 februarie", "29.02", "31 decembrie", "31.1"];
writeFileSync(join(out, "quick-cases.json"), JSON.stringify([...[...new Set(qaTexts)].map((t) => [qaToday, t]), ...qaDays.flatMap((d) => qaRel.map((t) => [d, t]))].map(([today, text]) => ({ today, text, ...quick(text, today) }))));

// Familia (4a): stări și pachete străine. „SECRET” stă în tot ce nu are voie să plece. Titlurile lipsă cu totul (`n` absent) și tipurile la care cardul site-ului se strică sunt doar în FamilyTest.
const fmFam = { code: "SECRETCODE", who: "Măriuca 👩‍👧 ș" }, fmHid = { note: "SECRET", p: 98765, hist: [{ d: "2020-01-02", p: 98765 }], att: [{ id: "x", n: "SECRET.pdf" }], car: "SECRET", snz: "2026-12-25", ad: 31 };
const fmTypes = Object.entries({ auto: ["itp", "rca", "cas", "alt", "zzz"], fac: ["cur", "idx", "xf"], casa: ["cen", "rgz", "xc"], san: ["den", "xs"], doc: ["ci", "xd"], fis: ["imp2", "du", "xt"], per: ["zi", "onom", "anv", "prog", "alt"] }).flatMap(([g, l]) => l.map((t) => [g, t]));
const fmItems = (n, o) => Array.from({ length: n }, (_, i) => ({ id: "i" + i, g: "per", t: "zi", n: `Ștefan „${i}” 🎂 <b>&"\\ țâșnește`, d: `2027-0${1 + i % 9}-1${i % 10}`, rep: i % 3 ? 12 : 0, auto: i % 2 == 0, sh: true, ...o }));
const fmGifts = (n) => Array.from({ length: n }, (_, i) => ({ t: `Cadou ${i} 🎁`, d: "SECRET", me: i % 2 == 0, sh: i % 4 != 3, l: "SECRET" }));
const fmStates = [
  { fam: fmFam, ppl: {}, items: fmTypes.flatMap(([g, t], i) => [{ id: "a" + i, g, t, n: "Ană & Ion", d: "2027-01-31", rep: 24, auto: true, sh: true, ...fmHid }, { id: "b" + i, g, t, n: "", d: "2027-02-28", rep: 0, auto: false, sh: true, ...fmHid }, { id: "c" + i, g, t, n: "SECRET", d: "2027-03-01", sh: false, ...fmHid }]) },
  { fam: fmFam, items: [{ id: "s", g: "sub", t: "sub", n: "SECRET", c: "m", d: "2027-01-01", sh: true, ...fmHid }, { id: "u", g: "per", t: "alt", n: "SECRET", d: "2027-01-01" }, { id: "z", g: "per", t: "alt", n: "SECRET", d: "2027-01-01", sh: 0 }, { id: "o", g: "per", t: "alt", n: "Bifat cu 1", d: "2027-01-01", sh: 1 },
    { id: "x", g: "fac", t: "cur", n: "Exemplu", d: "", rep: null, ex: 1, sh: true }, { id: "y", g: "doc", t: "ci", n: "Fără dată", sh: true }, { id: "w", g: "auto", t: "itp", n: "linie\nnouă\t", d: "rea", auto: 1, rep: 6, sh: true }],
    ppl: { ana: { n: "Ana", note: "SECRET", gifts: fmGifts(5), given: ["SECRET"] }, lung: { n: "ă".repeat(60), gifts: [{ t: "ț".repeat(120), sh: 1, me: 1 }] }, gol: { n: "SECRET", note: "" }, fara: { gifts: [{ sh: true }] } } },
  { fam: fmFam, items: fmItems(260, {}).map((x, i) => (i % 5 == 1 ? { ...x, sh: false, n: "SECRET" } : i % 5 == 2 ? { ...x, g: "sub", t: "sub", n: "SECRET" } : x)), ppl: { ana: { n: "Ana", gifts: fmGifts(40) }, ion: { n: "Ion 👴", gifts: fmGifts(40) } } },
  { fam: { code: "SECRETCODE", who: "Eu" }, items: [], ppl: null }, { fam: null, items: fmItems(2, {}), ppl: {} }, { items: fmItems(2, {}) },
];
ag.setTD(D0(TODAY));
const fmOut = [];
for (const state of fmStates) { ag.setS(structuredClone(state)); fmOut.push({ state, plain: state.fam ? await ag.famPlain() : null }); }
const fmIt = (l) => JSON.stringify({ w: "Mama", it: l, gc: [] }), fmT = (o) => ({ n: "T", d: "2027-01-05", t: "zi", g: "per", rep: 12, a: 1, ...o });
const fmPackets = [...fmOut.map((c) => c.plain).filter(Boolean),
  "", "nu e json", "{", "null", "{}", '{"w":"Doar nume"}', '{"w":null,"it":null,"gc":null}', '{"w":5,"it":{"0":1},"gc":"x"}', JSON.stringify({ w: "👪".repeat(40), it: 7, gc: true }),
  JSON.stringify({ w: "Mulți", it: fmItems(250, { a: 1 }), gc: fmGifts(120) }),
  fmIt(["", "rea", "2027-02-30", "2027-1-5", "0001-01-01", "0999-12-31", "1000-01-01", "9999-12-31", " 2027-01-05", "2027-01-05T10:00", "x".repeat(5000), 20270105, null, true].map((d) => fmT({ d, n: "Dată " + d }))),
  fmIt([5, null, true, "", "ț".repeat(5000), "👪".repeat(50)].map((n) => fmT({ n }))), fmIt([{}, { d: "2027-01-05" }, { n: "Fără dată" }]),
  fmIt([0, -1, -12, null, 0.5, 1.5, 2.5, 1200].flatMap((rep) => [0, 1, true, false, "", "1", null].map((a) => fmT({ rep, a, d: "2026-01-31", n: `rep ${rep} a ${JSON.stringify(a)}` })))),
  fmIt(["2024-02-29", "2023-12-31", "2026-01-31", "2026-08-31", "2026-10-30", "2026-12-15", "2026-12-16", "1950-05-31"].flatMap((d) => [1, 2, 6, 12, 24].flatMap((rep) => [0, 1].map((a) => fmT({ d, rep, a, n: `${d} la ${rep}, a ${a}` }))))),
];
const fmMembers = [];
for (const plain of fmPackets) fmMembers.push({ plain, out: (await ag.famRead([{ user_id: "eu", blob: "{}" }, { user_id: "altul", blob: plain }]))[0] ?? null });
const fmRows = ["2026-12-16", "2026-12-31", "2027-02-28", "2027-03-01", "2028-02-29", "2028-03-01"].map((today) => { ag.setTD(D0(today)); return { today, out: ag.famRows(fmMembers.map((m) => m.out).filter(Boolean)) }; });
ag.setTD(D0(TODAY));
// un pachet plin, criptat cu `derive` și `encr` ale site-ului (IV fix) și citit înapoi cu `decr` al lui
const fmCrypto = new Function("crypto", [/^const b64=.*;$/m, /^const unb64=.*;$/m, /^const hex=.*;$/m, /^async function derive\(code\)\{[\s\S]*?h:hex\(h\)\}\}$/m, /^async function encr\(.*\}$/m, /^async function decr\(.*\}$/m].map((re) => grab(q4b, re, `${re} în q4b.html`)).join("\n") + "\nreturn {derive,encr,decr}")({ subtle, getRandomValues: (a) => { a.set(iv); return a; } });
const fmKey = (await fmCrypto.derive(code)).key, fmCt = await fmCrypto.encr(fmKey, JSON.parse(fmOut[2].plain));
if (JSON.stringify(await fmCrypto.decr(fmKey, fmCt)) !== fmOut[2].plain) throw new Error("decr nu citește ce a scris encr");
const fmCodes = new Function([/^const FA=.*;$/m, /^const fmtCode=.*;$/m].map((re) => grab(q4b, re, `${re} în q4b.html`)).join("\n") + "\nreturn {FA,fmtCode}")();
writeFileSync(join(out, "family-cases.json"), JSON.stringify({ today: TODAY, tyn: ag.TYN, alphabet: fmCodes.FA, formatted: fmCodes.fmtCode(code), payload: fmOut, members: fmMembers, rows: fmRows, ct: { of: 2, code, iv: b64(iv), blob: fmCt } }));

// „Timp liber” (5a): ideile (q4a1, q4a2, q7c, q8d), listele și provocarea (q4c, q5e, q7c), weekendul și zilele libere (q4c, q5e), cu ceasul și întâmplarea fixate. DOM-ul e stubat; din HTML se citesc doar textele.
const [q4a1, q7c, q6, q6d] = ["q4a1", "q7c", "q6", "q6d"].map((p) => readFileSync(join(root, `src/parts/${p}.html`), "utf8"));
const allParts = readFileSync(join(root, "src/build.sh"), "utf8").match(/^cat .*$/m)[0].match(/q\w+(?=\.html)/g).map((p) => [p, readFileSync(join(root, `src/parts/${p}.html`), "utf8")]);
// Numărul de scrieri pe site; toate sunt și aici, în afară de: `breaks` (q5i, doar ținerea de minte), `saveIdea` (q8h, doar animația), `wkndIdeas` și `tg` (q8f, vremea automată, 5b), `savedView`, `pollCard` și cardurile nefolosite.
{ const all = allParts.map(([, t]) => t).join("\n");
  for (const [fn, n] of Object.entries({ CATS: 1, FB: 1, FW: 1, BUDS: 1, EXS: 1, TLK: 1, EVL0: 1, CNTK: 1, OUTW: 1, INW: 1, BSTEP: 1, TSTEP: 1, dayTitle: 1, nowSug: 1, useSug: 1, surprise: 1, fallback: 3, refine: 1, ideaWhere: 1, ideaPrice: 1, ideaDur: 1, ideaTags: 1, ideaCard: 2, saveIdea: 2, unsave: 1, toAgenda: 1, cleanQ: 1,
    cntFb: 1, cntTl: 1, cntCh: 1, evL: 1, HOL: 1, holYear: 1, isOff: 1, breaks: 4, wkndDays: 1, wkndBusy: 1, wkndIdeas: 2, brIdeas: 1, forYou: 1, budWk: 1, budBucket: 1, brItems: 1, brWarn: 1, chStreak: 1, chSet: 1, chSave: 1, tlAdd: 1, tlDone: 2, tlDel: 1, tlIdeas: 1, tlPick: 1, chCard: 2, listsView: 2, sitObj: 1, setCat: 1, mKey: 1, ttl: 1 })) {
    const at = `\\b${fn}(\\.\\w+|\\[[^\\]=]*\\]?\\])*`, k = all.match(new RegExp(`function ${fn}\\(|${at}\\s*=(?![=>])|${at}\\.(push|unshift|splice)\\(`, "g"))?.length;
    if (k !== n) throw new Error(`${fn}: ${k} scrieri pe site, așteptam ${n}`); } }
const once = (t, a, b) => { if (t.split(a).length !== 2) throw new Error("nu găsesc o singură dată: " + a); return t.replace(a, () => b); };
const lsWeek = once(once(slice(q4c, "const WD=", "/* plan cu prietenii", "weekend+provocare+liste q4c"), 'const WD=d=>d.toLocaleDateString(LOC(),{weekday:"short",day:"numeric",month:"short"});', "const WD=d=>fmt(d);"), "const HOL=(()=>{", "let HOL;const mkHOL=()=>HOL=(()=>{");
process.env.TZ = "UTC"; // site-ul adună 24 de ore, nu zile
const ls = new Function(`const RealDate=globalThis.Date,RealMath=globalThis.Math;let NOW=0,RND=()=>0;const Date=class extends RealDate{constructor(...a){if(a.length)super(...a);else super(NOW)}static now(){return NOW}},Math=Object.assign(Object.create(RealMath),{random:()=>RND()});
let S,CNT=null,cur=null,UC=0,VAL="",FSEG="",ideasView=()=>"",askIdeas=()=>{};const WEB=true,AI=null,window={LT_WEB:true},FREE_ITEMS=Infinity,uid=()=>"u"+(++UC),esc=s=>String(s),nice=s=>s,money=n=>String(n),LOC=()=>"ro",$=()=>({value:VAL,focus(){}});
const save=()=>{},render=()=>{},swap=()=>{},toast=()=>{},tap=()=>{},closeSheet=()=>{},openSheet=()=>{},drawItem=()=>{},invOn=()=>false,ideasFree=()=>true,can=()=>true;
const ${dayMs};${["td", "plus"].map((n) => grab(src, new RegExp(`^const ${n}=.*;$`, "m"), n)).join("\n")}
${q2Agenda.join("\n")}\n${lfc}\n${q3aAgenda.join("\n")}\n${q3cAgenda.join("\n")}\n${q8aTyn}
${slice(q4a1, "const CATS=", "/* lansare gratuită", "conținutul q4a1")}\n${slice(q4a1, "const dayTitle=", "function free(){", "nowSug q4a1")}\n${slice(q4a1, "function ideaCard(", "function savedView(", "ideaCard q4a1")}\n${slice(q4a1, "function setCat(", "</script>", "useSug q4a1")}
${grab(q4a2, /^const clip=.*;$/m, "clip")}\n${grab(q4a2, /^const cleanQ=.*;$/m, "cleanQ")}\n${slice(q4a2, "function fallback(){", "async function askIdeas", "fallback q4a2")}\n${slice(q4a2, "function saveIdea(", "/* ---------- cadouri", "saveIdea q4a2")}
${lsWeek}\n${slice(q5e, "function budWk(", "/* votul câștigător", "budWk q5e")}\n${slice(q5e, "function brItems(", "</script>", "brItems+tlDone q5e")}
${slice(q7c, "const cntCh=", "/* rapoarte:", "conținutul din panou q7c")}\n${slice(q8d, "const OUTW=", "/* vot pe link", "etichete+rafinare+rezerve q8d")}
const j=v=>v===undefined?null:JSON.parse(JSON.stringify(v)),on=now=>{NOW=+new RealDate(now);mkHOL()},set=(st,now)=>{S=structuredClone(st);UC=0;if(now)on(now)};
const put=a=>{[CAT,SIT,FLT.who,FLT.time,FLT.wx,FLT.en,BUD,DET]=a},ask=()=>[CAT,SIT,FLT.who,FLT.time,FLT.wx,FLT.en,BUD,DET];
return {CATS,FB,FW,BUDS,EXS,TLK,EVL0,CNTK,OUTW,INW,holYear,put,ask,
days:now=>{on(now);return[dayTitle(),nowSug().map(x=>x[0])]},use:x=>{put(["say","c1","Singur","O zi","Cald","Activ","Gratis","text"]);SUGS=[x];useSug(0);return ask()},
surprise:(a,r)=>{let i=0;RND=()=>r[i++];put(a);surprise();return ask()},
ideas:(a,cnt,shown,r)=>{let i=0;RND=()=>r[i++];CNT=cnt;put(a);IDEAS=shown.map(t=>({t}));const o=j(fallback());IDEAS=[];return{o,r:r.slice(0,i)}},
lines:l=>{CNT={fallback_ideas:l};return j(cntFb())},refine:(a,k)=>{put(a);refine(k);return ask()},
tags:(x,a,saved)=>{put(a);S={saved:[]};const m=ideaCard(x,0,saved).match(/<div class="itg">(.*?)<\\/div>/);return m?[...m[1].matchAll(/<span class="tag">(.*?)<\\/span>/g)].map(t=>t[1]):[]},
save:(st,x,now)=>{set(st,now);IDEAS=[x];saveIdea(0);return j(S)},unsave:(st,i)=>{set(st);unsave(i);return j(S)},draft:(x,now)=>{set({pro:true},now);IDEAS=[x];toAgenda(0);return j(cur)},
tlAdd:(st,k,n)=>{set(st);TLF=k;VAL=n;tlAdd();return j(S)},tlDone:(st,id,now)=>{set(st,now);tlDone(id);return j(S)},tlDel:(st,id)=>{set(st);tlDel(id);return j(S)},tlDet:(st,k)=>{set(st);TLF=k;tlIdeas();return DET},
offers:(st,c)=>{set(st);CNT=c;return[...listsView().matchAll(/<div class="sgl"><div class="mu sm">(.*?)<\\/div><div class="chips">(.*?)<\\/div>/g)].map(m=>[m[1],[...m[2].matchAll(/>\\+ (.*?)<\\/button>/g)].map(b=>b[1])])},
ch:(st,now,f,a)=>{set(st,now);if(f=="set")chSet(a);else if(a===null)chSave(1);else{VAL=a;chSave()}return j(S)},streak:(st,now)=>{set(st,now);return chStreak()},
chal:(c,now)=>{set({ch:{on:true}},now);CNT=c;if(!cntCh())return null;const h=chCard(),m=h.match(/<div class="mu" style="margin-top:4px">(?:<strong>(.*?)<\\/strong>\\. )?(.*?) <\\/div>/);return{title:m[1]??"",text:m[2],steps:[...h.matchAll(/<li>(.*?)<\\/li>/g)].map(x=>x[1])}},
events:c=>{CNT=c;return j(evL())},
breaks:now=>{on(now);return breaks().map(o=>[fmt(o.a),fmt(o.b),o.n,o.names.join(", "),o.leave?fmt(o.leave):null,o.ln??null])},
week:(st,now)=>{set(st,now);FLT.wx="";const h=forYou().match(/<div class="fyb"><strong>Minivacanță: .*?<\\/strong><div class="mu">(.*?)<\\/div>/),w=brWarn().match(/Minivacanță: (.*?)<\\/strong>.*?ai: (.*)\\. Rezolvă/);return{days:wkndDays().map(d=>fmt(d)),busy:wkndBusy(),soon:h?h[1]:null,warn:w?[w[1],w[2]]:null}},
wkAsk:(st,now,a)=>{set(st,now);put(a);wkndIdeas();return ask()},brAsk:(st,now,a)=>{set(st,now);put(a);brIdeas();return ask()},bud:st=>{set(st);return budWk()}}`)();

// Conținutul aplicației: textele în română, cum ajung în stare și în linkuri, și `en`: traducerea pe care o dă `tr()` al site-ului. Un text vizibil fără traducere oprește generarea.
const lsTr = new Function("parts", `const TYN={},S={lang:"en"};${slice(q6, "const I18N=", "function trText(", "tr q6")}\n${q6d.match(/<script>([\s\S]*?)<\/script>/)[1]}\nfor(const p of parts)(0,eval)("(I18N)=>{"+p+"}")(I18N);return s=>tr(s)??(Object.hasOwn(I18N.d,s)?I18N.d[s]:null)`)(
  allParts.slice(allParts.findIndex(([p]) => p == "q6d") + 1).flatMap(([p, t]) => { const l = t.match(/^ *Object\.assign\(I18N\.d,\{.*\}\);?$/gm) ?? []; if (l.length !== t.split("Object.assign(I18N.d").length - 1) throw new Error(`${p}: traduceri pe mai multe rânduri`); return l; }));
const lsNow = [...grab(q4a1, /function nowSug\(\)\{[\s\S]*?return o\.slice\(0,2\)\}/, "nowSug").matchAll(/o\.push\((\[.*?\}\])\)/g)].map((m) => new Function("return " + m[1])());
if (lsNow.length !== 6) throw new Error(`nowSug: ${lsNow.length} sugestii, așteptam 6`);
const lsDay = ["09", "14", "20"].map((h) => ls.days(`2027-01-01T${h}:00:00`)[0]), lsTags = ["afară", "în casă", "gratis", "sub 50 lei", "sub 150 lei", "peste 150 lei", "weekend", "o zi", "o seară", "sub o oră", "verifică vremea"];
const leisure = { cats: ls.CATS.map((c) => ({ k: c.k, n: c.n, s: c.s.map((s) => s.slice(0, 2)), f: ls.FB[c.k] })), fw: ls.FW, buds: ls.BUDS, now: lsNow, exs: ls.EXS.slice(0, 3), tlk: ls.TLK, events: ls.EVL0, day: lsDay, keys: ls.CNTK, out: ls.OUTW.source, in: ls.INW.source, en: {} };
for (const s of [...leisure.cats.flatMap((c) => [c.n, ...c.s.map((x) => x[1]), ...c.f.flatMap((x) => x.slice(0, 3))]), ...leisure.fw.flatMap((f) => [f[1], ...f[2]]), ...leisure.buds, ...[...leisure.now, ...leisure.exs].map((x) => x[0]), ...leisure.tlk.map((x) => x[1]), ...lsDay, ...lsTags, ...ls.holYear(2027).map((x) => x[1])]) {
  if (!s || /^~\d+ lei$/.test(s)) continue;
  const en = lsTr(s); if (en === null) throw new Error(`„${s}” nu are traducere pe site`); leisure.en[s] = en; }
// Detaliile scrise de sugestii: site-ul le lasă în română și în engleză, deci traducerea lor e a aplicației.
const lsDet = { "2 copii de 4 și 7 ani": "2 kids aged 4 and 7", "iarnă, luminițe și târguri de sărbători": "winter, lights and holiday fairs" };
for (const s of [...leisure.now, ...leisure.exs].map((x) => x[1].det).filter(Boolean)) { if (!lsDet[s]) throw new Error(`„${s}” nu are traducere în lsDet`); leisure.en[s] = lsDet[s]; }
// Vremea automată (q8f): cuvintele prognozei trec prin regula „Azi: …” a site-ului, fiindcă nu sunt în dicționar.
const q8f = readFileSync(join(root, "src/parts/q8f.html"), "utf8");
const wx = new Function(`let W=null,NOW="";const td=()=>new Date(NOW),${grab(src, /\bfmt=.*;$/m, "fmt")}\n${slice(q8f, "function wxWord(", "async function wxFetch", "regulile vremii q8f").replace(/^function wxApply.*$/m, "")}
const wxGet=()=>W;return{word:wxWord,kind:wxKind,days:(d,now)=>{W={d};NOW=now;return[wxDay(0),wxSat()]}}`)();
const wxSyms = [..."clearsky_day fair_night partlycloudy_day cloudy rainshowers_day lightrain rain heavyrain heavyrainshowers_night rainandthunder heavysleet sleetshowers_day lightsnow snow snowshowersandthunder_day fog".split(" "), "", "altceva"];
for (const w of new Set(wxSyms.map((s) => wx.word(s)[1]).filter(Boolean))) { const en = lsTr("Azi: 1°, " + w); if (!en?.startsWith("Today: 1°, ") || en.endsWith(w)) throw new Error(`„${w}” nu are traducere pe site`); leisure.en[w] = en.slice("Today: 1°, ".length); }
const wxKinds = wxSyms.flatMap((sy) => [-5, 7, 8, 26, 27].flatMap((mx) => [[0, 0], [0.9, 1], [1, 0], [0, 2]].map(([pr, wet]) => { const d = { mn: mx - 4, mx, pr, wet, sy }; return [d, wx.kind(d), ...wx.word(sy)]; })));
const wxData = { now: { tp: 3, sy: "rain" }, days: [0, 1, 2, 3].map((n) => ({ d: wkD("2026-12-31", n), mn: n, mx: 9 + n, pr: 0, wet: 0, sy: "rain" })) }, wxText = (d) => (d ? `${d.d} ${d.mn} ${d.mx}` : null);
writeFileSync(join(out, "weather-cases.json"), JSON.stringify({ kinds: wxKinds, data: wxData, days: Array.from({ length: 8 }, (_, i) => wkD("2026-12-30", i)).map((today) => { const [at, sat] = wx.days(wxData, today + "T12:00:00").map(wxText); return { today, at, sat }; }) }));
writeFileSync(join(mainRes, "leisure.json"), JSON.stringify(leisure));

let lsSeed = 20270101; const lsRnd = () => (lsSeed = (lsSeed * 1103515245 + 12345) % 2147483648) / 2147483648, lsDraws = (n) => Array.from({ length: n }, () => Math.floor(lsRnd() * 1e6) / 1e6);
const lsNo = ["", "", "", ""], lsCat = (k) => [k, leisure.cats.find((c) => c.k == k).s[0][0]];
const lsAsk = (k, { who = "", time = "", wx = "", en = "", bud = "Orice buget", det = "" } = {}) => [...lsCat(k), who, time, wx, en, bud, det];
const lsGrid = Array.from({ length: 12 }, (_, m) => m + 1).flatMap((m) => [1, 2, 3, 4, 5, 6, 7].flatMap((d) => [0, 11, 12, 13, 14, 16, 17, 18, 23].map((h) => `2027-${String(m).padStart(2, "0")}-${String(d).padStart(2, "0")}T${String(h).padStart(2, "0")}:${h % 2 ? "59" : "00"}:00`)));
// Lista din panou: 120 de idei, ca azi pe server, în toate felurile de categorii și costuri.
const lsNames = ["Acasă", "afara", "Cu cineva", "Pentru mine", "Social", "  AFARĂ "], lsWords = ["Plimbare în parc", "Film clasic", "Muzeu", "Atelier de lut", "Picnic", "Seară de povești", "Drumeție", "Cafenea nouă", "Gătit", "Antrenament", "Excursie de o zi", "Citit"], lsCosts = ["gratis", "~30 lei", "~90 lei", "Gratis", "", "~200 lei"];
const lsPanel = Array.from({ length: 120 }, (_, i) => `${lsNames[i % 6]} | ${lsWords[(i * 7) % 12]} ${i} | Text ${i}, ${["seara", "afară", "în casă", "10 minute"][i % 4]} | ${lsCosts[(i * 5 + (i % 7)) % 6]}`);
const lsPanels = { none: null, empty: { fallback_ideas: [] }, big: { fallback_ideas: lsPanel }, small: { fallback_ideas: ["Acasă | Unu | a | gratis", "Doi fără categorie", "Afară | Trei | b", "Acasă | Patru | c | 40 lei", "x | Cinci | d | gratis"] }, outOnly: { fallback_ideas: ["Afară | Lac | l", { t: "Munte", k: "out" }] } };
const lsIdeas = [], lsWhole = {}; // `out` ține titlurile, `whole` ideile întregi, pe copie din panou și titlu
const lsAdd = (p, a, shown) => { const { o, r } = ls.ideas(a, lsPanels[p], shown, lsDraws(125)), out = o.map((x) => x.t), w = (lsWhole[p] ??= {});
  for (const x of o) if (JSON.stringify(w[x.t] ??= x) !== JSON.stringify(x)) throw new Error(`„${x.t}”: două idei cu același titlu`);
  lsIdeas.push({ p, a, r, shown, out }); return out; };
for (const p of Object.keys(lsPanels)) for (const c of leisure.cats) for (const bud of leisure.buds) for (const time of ["", "1 oră", "O zi"]) for (const wx of ["", "Ploaie", "Frig"]) {
  const a = lsAsk(c.k, { bud, time, wx }), first = lsAdd(p, a, []); if (!wx) lsAdd(p, a, first); } // de două ori la rând: a doua oară cu ce s-a arătat
const lsLines = ["Acasă | T | D | C", "acasă|T|D|C", "ACASĂ | T", "Acasa", "Acasă |", " | T | D", "T", "", " ", "|", "T | D | C", "Cu  cineva | T", "cu cineva | T | D | C | în plus", "Pentru tine | T", "social|T", "me|T", "home | home", "Necunoscut | T | D | C", "Afară | " + "ș".repeat(90) + " | " + "d".repeat(260) + " | " + "c".repeat(30), "Afară | " + "👍".repeat(45), "Afara\u0306 | NFD",
  null, 5, true, [], ["Acasă | x"], {}, { t: "T" }, { k: "home", t: "T", d: "D", c: "C", m: "parc, lac! Țânț-ar  2 🎂 x" }, { cat: "AFARĂ", t: "T" }, { k: "acasa", title: "T", text: "D", cost: "C" }, { k: "Cu cineva", name: "N", desc: "D" }, { t: "", title: "A doua" }, { t: 0, title: 7, d: 5, c: true }, { t: null, d: "fără titlu" }, { t: "T", m: "x".repeat(70) }, { t: "T", m: "\u00a0 a\u2003b \n" }];
const lsTagIdeas = [...Object.values(ls.FB).flat().map((x) => ({ t: x[0], d: x[1], c: x[2] })), ...["Parc", "PARC", "Xparc", "_parc", "ăparc", "parcare", "Ștrand", "la ștrand", "xștrand", "În casă", "stă în casă", "ceva xîn casă", "ACASĂ", "Drumeţie", "Drumeție", "antrenament", "Oraș", "Grădină", "Lacul", "palatul", "Film în parc", "Muzeu în parc", "Cafenea pe plajă", "TEATRU afară", "baie", "băiețel", "cort în curte", "Cinematograf", "fără cazare", "două zile", "toată ziua", "de o zi", "prima zi", "Seara", "CINĂ", "20 de minute", "1 oră", "o oră", "scurt", "descurtat", "săptămână"].map((t) => ({ t, d: "", c: "" })),
  ...["gratis", "GRATUIT", "0 lei", "10 lei", "100 lei", "~50 lei", "51 lei", "150 lei", "151", "0", "x0 lei", "00 lei", "lei", "1 234 lei", "50-60 lei", "sub 50 lei", "Sub 150 lei", "12345678901234567890 lei", "٤٥ lei", "", "3,5 lei", "Gratis "].map((c) => ({ t: "Ceva", d: "nimic", c }))];
const lsTagOut = lsTagIdeas.flatMap((x) => [...leisure.cats.map((c) => [c.k, c.k == "out" ? "Frig" : ""]), ["home", "Ploaie"], ["soc", "Frig"], ["soc", "Cald"], ["me", "Ploaie"]].map(([k, wx]) => { const a = lsAsk(k, { wx }); return { x, a, out: ls.tags(x, a, false) }; }).concat([{ x, a: null, out: ls.tags(x, lsAsk("soc"), true) }]));
for (const t of lsTagOut.flatMap((c) => c.out)) if (!lsTags.includes(t)) throw new Error(`eticheta „${t}” nu e în lsTags`);
const lsIdea = (i, o = {}) => ({ t: "Idee " + i, d: "Text " + i, c: "", m: "", ...o }), lsSaved = (n) => Array.from({ length: n }, (_, i) => ({ ...lsIdea(i), ts: 1e12 + i, ...(i % 3 ? {} : { ai: 1, zz: [i] }) })), lsAt = "2027-01-01T10:00:00";
const lsSaveIn = [{ xyz: 1 }, { saved: null }, { saved: [] }, { saved: lsSaved(3) }, { saved: lsSaved(59) }, { saved: lsSaved(60) }, { saved: [lsSaved(1)[0], ...lsSaved(2)] }];
const lsSaveOut = lsSaveIn.flatMap((state) => [lsIdea(0), lsIdea(1, { d: "alt text" }), lsIdea(99, { t: "Ștrand „nou”", c: "~30 lei", m: "parc" })].map((x) => ({ state, x, now: +new Date(lsAt), out: ls.save(state, x, lsAt).saved })));
const lsUnsave = [0, 2].map((i) => ({ state: lsSaveIn[3], i, out: ls.unsave(lsSaveIn[3], i).saved }));
const lsDrafts = [lsIdea(1), lsIdea(2, { t: "ț".repeat(80) })].flatMap((x) => ["2027-01-01", "2026-12-28", "2028-02-25", "2027-03-25"].map((today) => ({ x, today, out: ls.draft(x, today + "T12:00:00") })));
const lsTl = [{ id: "a", k: "film", n: "Dune", dn: false, zz: 1 }, { id: "b", k: "film", n: "Ștefan cel Mare", dn: true }, { id: "c", k: "carte", n: "Ion", dn: false }, ...Array.from({ length: 7 }, (_, i) => ({ id: "l" + i, k: "loc", n: "Loc lung ".repeat(8) + i, dn: i == 2 }))], lsFull = Array.from({ length: 300 }, (_, i) => ({ id: "f" + i, k: "alt", n: "N" + i, dn: false }));
const lsTlStates = [{}, { tl: null }, { tl: lsTl }, { tl: lsTl, ch: { on: true } }, { tl: lsTl, ch: { on: true, m: { "2026-12": { t: "x", d: "2026-12-01" } } } }, { tl: lsTl, ch: { on: true, m: { "2027-01": { t: "deja", d: "2027-01-01" } } } }, { tl: lsTl, ch: { on: false, m: {} } }, { tl: lsTl, ch: null }];
lsTlStates.push({ tl: lsFull.slice(1) }, { tl: lsFull }); // `i` = starea din `states`; la adăugare ajung primul element și câte sunt
const lsLists = { states: lsTlStates, add: [0, 1, 2, 8, 9].flatMap((i) => ["Dune", "  Ștrand ", "", "  ", "x".repeat(90)].map((n) => { const o = ls.tlAdd(lsTlStates[i], "rest", n).tl ?? []; return { i, n, size: o.length, first: o[0] ?? null }; })),
  done: lsTlStates.slice(0, 8).flatMap((state, i) => ["a", "b", "nope"].flatMap((id) => ["2027-01-01", "2026-12-31"].map((today) => { const o = ls.tlDone(state, id, today + "T12:00:00"); return { i, id, today, dn: o.tl?.filter((x) => x.dn).map((x) => x.id) ?? [], ch: o.ch ?? null }; }))),
  del: [0, 1, 2].flatMap((i) => ["a", "nope"].map((id) => ({ i, id, out: ls.tlDel(lsTlStates[i], id).tl }))), det: ["film", "carte", "rest", "loc"].map((k) => [k, ls.tlDet({ tl: lsTl }, k)]) };
const lsOffers = [null, {}, { try_lists: "x" }, { try_lists: [] }, { try_lists: [null, 5, {}, { name: "Fără listă" }, { name: "Goală", items: [] }, { name: "", items: ["a"] }, { name: "Filme", items: ["Dune", "DUNE", "Barbie", "", "Ștefan Cel Mare", 5] }, { name: "N".repeat(70), items: Array.from({ length: 20 }, (_, i) => "Titlu " + i + "x".repeat(i * 6)) }] }, { try_lists: Array.from({ length: 8 }, (_, i) => ({ name: "L" + i, items: ["o" + i] })) }].map((c) => ({ c, state: { tl: lsTl }, out: ls.offers({ tl: lsTl }, c) }));
const lsM = (...k) => ({ on: true, m: Object.fromEntries(k.map((x) => [x, { t: "T " + x, d: x + "-05" }])) }), lsRun = (y, m, n) => Array.from({ length: n }, (_, i) => { const x = y * 12 + m - 1 - i; return `${Math.floor(x / 12)}-${String(x % 12 + 1).padStart(2, "0")}`; });
const lsCh = [{}, { ch: null }, { ch: {} }, { ch: { on: false, m: {} } }, { ch: lsM("2027-01") }, { ch: lsM("2026-12", "2026-11") }, { ch: lsM("2027-01", "2026-12", "2026-10") }, { ch: lsM("2026-11") }, { ch: lsM(...lsRun(2026, 12, 60)) }, { ch: lsM(...lsRun(2026, 12, 75)) }, { ch: { ...lsM(...lsRun(2027, 1, 14)), zz: 1 } }];
const lsChOut = lsCh.flatMap((state) => ["2027-01-31", "2026-12-31"].map((today) => { const now = today + "T12:00:00"; return { state, today, streak: ls.streak(state, now), on: ls.ch(state, now, "set", true).ch, off: ls.ch(state, now, "set", false).ch, done: ["  Olărit cu Ștefan ", "x".repeat(90), " ", null].map((t) => [t, ls.ch(state, now, "done", t).ch ?? null]) }; }));
const lsChal = [null, {}, { month: "2027-01" }, { month: "2026-12", title: "Veche" }, { month: "2027-01", title: "Patinaj", text: "Mergeți la patinoar.", steps: ["Unu", "Doi"] }, { month: "2027-01", title: "", text: "Doar text" }, { month: "2027-01", title: "T".repeat(70), text: "x".repeat(220), steps: Array.from({ length: 7 }, (_, i) => "p".repeat(98 + i)) }, { month: "2027-01", title: "T", text: "D", steps: "x" }].map((c) => ({ c: { challenge: c }, out: ls.chal({ challenge: c }, lsAt) }));
const lsEvents = [null, {}, { rules: {} }, { rules: { events: "x" } }, { rules: { events: [] } }, { rules: { events: [["Bun", "https://a.ro/x?y=1"], ["http", "http://a.ro"], ["js", "javascript:alert(1)"], ["spațiu", "https://a.ro/ x"], ["ghilimele", "https://a.ro/\"x"], ["", "https://b.ro"], ["Fără"], "x", null, ["Gol", "https://"], ["ș", "https://ș.ro"], ["3", "https://c.ro"], ["4", "https://d.ro"], ["5", "https://e.ro"], ["6", "https://f.ro"]] } }].map((c) => ({ c, out: ls.events(c) }));
// Zilele libere și weekendul: fiecare zi din decembrie 2026 până în ianuarie 2028, plus prima zi a fiecărui an cu toată lista.
const lsDates = Array.from({ length: 400 }, (_, i) => wkD("2026-12-15", i)), lsWkItem = (id, g, t, d, o = {}) => ({ id, g, t, n: "N" + id, d, ...o });
const lsWkState = { items: [["2026-12-25", "fac", "cur"], ["2027-01-02", "per", "ev"], ["2027-01-03", "auto", "itp"], ["2027-01-01", "fis", "imp"], ["2027-05-02", "fac", "gaz"], ["2027-05-01", "per", "zi"], ["2027-04-30", "sub", "sub"], ["2027-10-31", "san", "den"], ["2027-10-30", "per", "prog"], ["2027-06-20", "doc", "ci"], ["2027-12-31", "fac", "net"], ["2028-01-01", "per", "onom"]].map(([d, g, t], i) => lsWkItem("w" + i, g, t, d)).concat([lsWkItem("ex", "fac", "apa", "2027-01-02", { ex: 1 }), lsWkItem("rea", "fac", "apa", "2027-02-30"), { id: "gol" }]) };
const lsWeeks = lsDates.map((today) => ({ today, ...ls.week(lsWkState, today + "T12:00:00") })), lsBuds = [{}, { bud: null }, ...[0, -4, 100, 199, 200, 599, 600, "300", "x"].map((fun) => ({ bud: { inc: 0, fun } }))];
const lsWkAsk = lsBuds.map((b) => ({ ...lsWkState, ...b })).flatMap((state, i) => (i ? ["2027-01-02"] : ["2027-01-01", "2027-01-03", "2027-02-01", "2027-10-29", "2027-12-31"]).flatMap((today) => ["", "Cald"].map((wx) => { const a = lsAsk("soc", { wx, who: "Familie", bud: "Gratis", det: "vechi" }); return { bud: state.bud ?? null, today, a, week: ls.bud(state), out: ls.wkAsk(state, today + "T12:00:00", a), br: ls.brAsk(state, today + "T12:00:00", a) }; })));
writeFileSync(join(out, "leisure-cases.json"), JSON.stringify({ now: lsGrid.map((n) => [n, ...ls.days(n)]), use: [...leisure.now, ...leisure.exs].map((x) => [x[0], ls.use(x)]), surprise: Array.from({ length: 40 }, () => { const r = lsDraws(2), a = lsAsk("say", { who: "Singur", time: "O zi", wx: "Frig", en: "Activ", bud: "Sub 50 lei", det: "x" }); return { r, a, out: ls.surprise(a, r) }; }),
  panels: lsPanels, ideas: lsIdeas, whole: lsWhole, lines: lsLines.map((l) => [l, ls.lines([l])[0] ?? null]), linesAll: ls.lines(lsLines).length,
  refine: leisure.cats.flatMap((c) => leisure.buds.flatMap((bud) => ["", ...leisure.fw[1][2]].flatMap((time) => ["", "Ploaie", "Cald"].flatMap((wx) => ["cheap", "short", "in", "rain"].map((how) => { const a = lsAsk(c.k, { bud, time, wx, det: "d" }); a[1] = c.s[2][0]; return [how, a, ls.refine(a, how)]; }))))),
  tags: lsTagOut, save: lsSaveOut, unsave: lsUnsave, drafts: lsDrafts, lists: lsLists, offers: lsOffers, ch: lsChOut, challenge: lsChal, events: lsEvents,
  breaks: ["2025", "2026", "2027", "2028", "2029", "2030"].map((y) => [y + "-01-01", ls.breaks(y + "-01-01T12:00:00")]), next: lsDates.map((d) => [d, ls.breaks(d + "T12:00:00")[0]]), weekState: lsWkState, weeks: lsWeeks, weekAsk: lsWkAsk }));
process.env.TZ = "Europe/Bucharest";
