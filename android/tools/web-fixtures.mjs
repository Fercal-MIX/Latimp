// Generează fișierele-oracol din codul real al site-ului (src/parts/q2.html). Nu edita ieșirea de mână.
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
