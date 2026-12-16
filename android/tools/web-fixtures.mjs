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

// Agenda: aceleași funcții ca în q2.html/q3a.html, cu ziua de azi fixată și carsMigrate gol.
const q3a = readFileSync(join(root, "src/parts/q3a.html"), "utf8");
const grab = (text, re, what) => { const m = text.match(re); if (!m) throw new Error(`nu găsesc ${what}`); return m[0]; };
const dayMs = grab(src, /\bDAY=864e5/, "DAY in q2.html");
const q2Agenda = ["pd", "fmt", "addM", "mon", "okDate"].map((n) => grab(src, new RegExp(`^const ${n}=.*;$`, "m"), `${n} in q2.html`));
const lfc = grab(src, /^const LFC=.*;$/m, "LFC") + "\n" + grab(src, /^const left=.*;$/m, "left");
const q3aAgenda = [/^const TYN=.*;$/m, /^const maxT=.*;$/m, /^const ttl=.*;$/m, /^const sev=.*;$/m, /^function roll\(\)\{.*\}$/m].map((re) => grab(q3a, re, String(re) + " in q3a.html"));
const TODAY = "2026-12-16";
const ag = new Function(`let S;const ${dayMs};const td=()=>new Date(2026,11,16);function carsMigrate(){}
${q2Agenda.join("\n")}\n${lfc}\n${q3aAgenda.join("\n")}
return {setS:v=>{S=v},get S(){return S},roll,maxT,sev,ttl,mon,okDate,left,TYN}`)();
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
];
const agOut = agStates.map((st) => {
  ag.setS(structuredClone(st)); ag.roll(); const rolled = structuredClone(ag.S);
  const rows = rolled.items.map((x) => { const ok = ag.okDate(x.d); const n = ok ? ag.left(x.d) : null;
    return { id: x.id, left: n, sev: ok ? ag.sev(n) : "", title: ag.ttl(x) ?? "", monthly: x.g === "sub" ? ag.mon(x) : null }; });
  return { in: st, rolled, rows };
});
writeFileSync(join(out, "agenda-cases.json"), JSON.stringify({ today: TODAY, tyn: ag.TYN, states: agOut }));
