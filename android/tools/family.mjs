// Familia în proba pe emulator, cu criptarea site-ului (`derive`, `encr`, `decr` din src/parts/q4b.html), nu cu cea din Kotlin.
//   node family.mjs put <server fals> <cont> <cod> <nume> <titlu=peste câte zile>…   pachetul altui telefon, criptat aici și pus pe server
//   node family.mjs read <server fals> <cont> <cod> <expresie JS cu `p` = pachetul>  iese 0 dacă rândul contului are amprenta codului, se decriptează cu el și expresia e adevărată
import { readFileSync } from "node:fs";
const q4b = readFileSync(new URL("../../src/parts/q4b.html", import.meta.url), "utf8"), i = q4b.indexOf("const b64="), j = q4b.indexOf("async function famSetup(){");
if (i < 0 || j < i) throw new Error("nu găsesc criptarea în q4b.html");
const { derive, encr, decr } = new Function(`${q4b.slice(i, j)}\nreturn {derive,encr,decr}`)();
const [cmd, fake, user_id, code, ...rest] = process.argv.slice(2), k = await derive(code);
if (cmd === "put") {
  const day = (n) => { const d = new Date(); d.setDate(d.getDate() + Number(n)); return d.toISOString().slice(0, 10); };
  const it = rest.slice(1).map((x) => { const [n, d] = x.split("="); return { n, d: day(d), t: "prog", g: "per", rep: 0, a: 0 }; });
  const r = await fetch(`${fake}/_family`, { method: "POST", body: JSON.stringify({ user_id, group_hash: k.h, blob: await encr(k.key, { w: rest[0], it, gc: [] }) }) });
  process.exit(r.ok ? 0 : 1);
}
const row = (await (await fetch(`${fake}/_family`)).json()).find((r) => r.user_id === user_id);
if (!row) { console.log(`${user_id} nu are pachet pe server`); process.exit(1); }
if (row.group_hash !== k.h) { console.log("amprenta de pe server e a altui cod"); process.exit(1); }
const p = await decr(k.key, row.blob); // aruncă dacă nu se decriptează
console.log(JSON.stringify(p));
process.exit(eval(rest[0]) ? 0 : 1);
