// Generează fișierele-oracol din codul real al site-ului (src/parts/q2.html, q3a.html, q4b.html). Nu edita ieșirea de mână.
import { readFileSync, writeFileSync, mkdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..", "..");
const out = join(root, "android/core/src/test/resources/web");
const src = readFileSync(join(root, "src/parts/q2.html"), "utf8");
const pick = (re, what) => { const m = src.match(re); if (!m) throw new Error(`nu găsesc ${what} în q2.html`); return m[0]; };
const freshSrc = pick(/const fresh=.*;$/m, "fresh");
const migSrc = pick(/function mig\(o\)\{.*\}$/m, "mig");
const { fresh, mig } = new Function(`${freshSrc}\n${migSrc}\nreturn {fresh,mig}`)();

const inputs = [
  {}, { warn: 14 }, { nt: "x", ui: null },
  { nt: { d: 3 }, ui: { fs: "l" }, items: [{ id: "a", g: "sub", t: "sub", n: "Netflix" }] },
  { xyz: { k: [1, 2] }, lang: "en" },
  { warn: 0 }, { warn: "14" }, { nt: null, warn: 5 }, { warn: 5, nt: { h: "08:00" } }, { warn: "Infinity" },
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
const TODAY = "2026-12-16";
// can() fără acces plătit: mT(x) cade pe maxT(), ca în aplicația fără memento personalizat.
const normCSrc = grab(q3a, /^const normC=.*;$/m, "normC"), findCarSrc = grab(q3a, /^const findCar=.*;$/m, "findCar");
const carsMigrateSrc = grab(q3a, /^function carsMigrate\(\)\{[\s\S]*?\n if\(ch&&S\.at\)save\(\)\}$/m, "carsMigrate");
const ag = new Function(`let S,UC=0;const uid=()=>"u"+(++UC),save=()=>{};const ${dayMs};const td=()=>new Date(2026,11,16);const can=()=>false;
${normCSrc}\n${findCarSrc}\n${carsMigrateSrc}
${q2Agenda.join("\n")}\n${lfc}\n${q3aAgenda.join("\n")}\n${q3cAgenda.join("\n")}\n${q8aTyn}
return {setS:v=>{S=v;UC=0},get S(){return S},roll,carsMigrate,maxT,sev,ttl,mon,okDate,left,stat,TYN,GN}`)();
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
// Utilizator GRATUIT (can()=false, fără chei Control), cu limitele FREE_ITEMS/FREE_CARS ocolite (le decide serverul, etapa 6) și gate() deschis.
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
const uid=()=>"u"+(++UC),save=()=>{},closeSheet=()=>{},render=()=>{},drawItem=()=>{},openPlan=()=>{},haptic=()=>{},swap=()=>{},toast=m=>{TOAST=m},gate=()=>false,can=()=>false,fxCard=()=>{},undoToast=(m,f)=>{UT.push(f)};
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
