// Ajutor pentru proba pe emulator: găsește elemente în `uiautomator dump` și le atinge.
//   node ui.mjs find <text|desc>     scrie "x y" (centrul) când apare; iese 1 după ~25 s
//   node ui.mjs tap <text|desc>      la fel, apoi atinge; --scroll derulează foaia cât timp nu apare
//                                    (ce stă sub bara plutitoare a paginii se derulează întâi)
//   node ui.mjs edit <n|last>        atinge al n-lea câmp de text (1 = nume, 2 = preț la abonament)
//   node ui.mjs edit <etichetă>     câmpul de sub eticheta cu textul exact: rândul „Adaugă rapid” schimbă numerele câmpurilor
//   node ui.mjs more <text>          atinge „⋯” de pe cardul care conține textul
//   node ui.mjs tapin <text> <buton> atinge butonul (text exact) de sub titlul cardului care conține textul
//   --last: pentru more/tapin, cardul de jos câștigă (titlul apare și în cardul „Următorul” de sus); la find/tap, nodul de jos (eticheta filei Agendă are textul titlului ecranului)
//   node ui.mjs card <titlu> <regex> iese 0 când există un card cu titlul exact și, chiar sub el (cel mult 150 px), un text care se potrivește (preț, etichetă); nu atinge nimic. Cartonașul din „Ce urmează” și eroul n-au prețul sau eticheta cardului.
//   node ui.mjs front <regex>        cartonașul din față: dintre nodurile potrivite, cel mai aproape de mijlocul ecranului pe lățime; scrie „x y titlu / text / etichete”, pe un rând
//   node ui.mjs absent <text>       o singură privire (doar ecranul vizibil): iese 0 dacă elementul NU e, 1 dacă e sau dacă dump-ul nu reușește
//   node ui.mjs taps <a> <b> …     atinge pe rând nodurile cu textele exacte, găsite într-o singură privire (tastele PIN-ului)
//   node ui.mjs texts                scrie tot ce are text, cu marginile
//   --all: caută în toate ferestrele, nu doar în cea activă
//   --tall, --tallest: la tapin și more, cardul e înalt (trei rânduri de etichete; și text mare)
//   --dry: la tapin și more scrie doar coordonatele, fără să atingă
//   --once: o singură încercare
//   --box: la find scrie marginile, „stânga sus dreapta jos”
//   --text: la tap/find scrie textul nodului găsit (sau descrierea, dacă n-are text), nu coordonatele
//   --checked: doar nodurile bifate (căsuțe, comutatoare)
//   --re: textul e o expresie regulată, ancorată de tine (^…$), peste text sau descriere
import { execFileSync } from "node:child_process";
const adb = (...a) => execFileSync("adb", a, { encoding: "utf8", maxBuffer: 1 << 24 });
const dump = () => {
  try {
    const x = adb("exec-out", "uiautomator", "dump", ...(process.argv.includes("--all") ? ["--windows"] : []), "/dev/tty");
    const dec = (s) => s.replace(/&quot;/g, '"').replace(/&apos;/g, "'").replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&amp;/g, "&");
    return [...x.matchAll(/<node ([^>]*?)\/?>/g)].map((m) => {
      const a = Object.fromEntries([...m[1].matchAll(/([\w-]+)="([^"]*)"/g)].map((k) => [k[1], dec(k[2])]));
      const b = (a.bounds || "").match(/\[(\d+),(\d+)\]\[(\d+),(\d+)\]/);
      return { text: a.text || "", desc: a["content-desc"] || "", cls: a.class || "", checked: a.checked === "true", box: b ? b.slice(1).map(Number) : [0, 0, 0, 0] };
    });
  } catch { return []; }
};
const mid = (n) => [Math.round((n.box[0] + n.box[2]) / 2), Math.round((n.box[1] + n.box[3]) / 2)];
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const [cmd, arg, ...flags] = process.argv.slice(2);
const scroll = flags.includes("--scroll");
const tap = ([x, y]) => adb("shell", "input", "tap", String(x), String(y));
const has = flags.includes("--has"); // --has: textul conține (cardul unit are titlul, data și prețul într-un singur nod)
const re = flags.includes("--re") || cmd === "front" ? new RegExp(arg) : null;
const exact = (n) => re ? re.test(n.text) || re.test(n.desc) : has ? (n.text + "\n" + n.desc).includes(arg) : n.text === arg || n.desc === arg;
const BAR = 2040; // de aici în jos stă bara plutitoare de jos (pixel_6, 2400 px): un buton de card de sub ea nu se atinge, se derulează întâi
const NEAR = flags.includes("--tallest") ? 1000 : flags.includes("--tall") ? 560 : 450; // butonul e al cardului doar dacă e aproape de titlu (titlul apare și în cardul „Următorul”, mult deasupra primului card)
const cards = (nodes) => { const c = nodes.filter((n) => (n.text + n.desc).includes(arg) && !n.cls.includes("EditText")); return flags.includes("--last") ? c.reverse() : c; };
const pick = (nodes) => {
  if (flags.includes("--checked")) { // bifa stă pe rândul întreg, textul e un nod din el
    const on = nodes.filter((n) => n.checked);
    return nodes.find((n) => exact(n) && on.some((o) => o.box[1] <= mid(n)[1] && mid(n)[1] <= o.box[3] && o.box[0] <= n.box[2]));
  }
  if (cmd === "edit" && !/^(last|\d+)$/.test(arg)) {
    const lab = nodes.find((n) => n.text === arg && !n.cls.includes("EditText"));
    return lab && nodes.filter((n) => n.cls === "android.widget.EditText" && n.box[1] >= lab.box[3] - 20 && n.box[1] - lab.box[3] < 120 && n.box[0] <= lab.box[0] + 20 && n.box[2] >= lab.box[0]).sort((a, b) => a.box[1] - b.box[1])[0];
  }
  if (cmd === "edit") return nodes.filter((n) => n.cls === "android.widget.EditText").at(arg === "last" ? -1 : Number(arg) - 1);
  if (cmd === "front") { const half = Math.max(...nodes.map((n) => n.box[2])) / 2; return nodes.filter(exact).sort((a, b) => Math.abs(mid(a)[0] - half) - Math.abs(mid(b)[0] - half))[0]; }
  if (cmd === "card") {
    const rx = new RegExp(flags.find((f) => !f.startsWith("--")));
    return nodes.filter((t) => t.text === arg).find((t) => nodes.some((o) => o !== t && rx.test(o.text + "\n" + o.desc) && o.box[1] >= t.box[1] - 20 && o.box[1] - t.box[1] < 150));
  }
  if (cmd === "more") {
    const more = nodes.filter((n) => (n.desc === "Mai multe acțiuni" || n.desc.startsWith("Mai multe")) && mid(n)[1] < BAR);
    for (const card of cards(nodes)) {
      const m = more.filter((o) => mid(o)[1] > card.box[1] && mid(o)[1] - card.box[1] < NEAR).sort((a, b) => a.box[1] - b.box[1])[0]; // primul „⋯” sub titlu e al cardului
      if (m) return m;
    }
    return undefined;
  }
  if (cmd === "tapin") {
    const lab = flags.find((f) => !f.startsWith("--"));
    for (const card of cards(nodes)) {
      const b = nodes.filter((o) => (o.text === lab || o.desc === lab) && mid(o)[1] < BAR && mid(o)[1] > card.box[1] && mid(o)[1] - card.box[1] < NEAR).sort((a, c) => a.box[1] - c.box[1])[0]; // primul buton sub titlu e al cardului
      if (b) return b;
    }
    return undefined;
  }
  const n = flags.includes("--last") ? [...nodes].reverse().find(exact) : nodes.find(exact);
  const bar = scroll && cmd === "tap" && n && nodes.findLast((o) => o.text === "Timp liber" || o.text === "Free time"); // ultimul: în fila ei și titlul are textul acesta; pagina, nu o foaie: sub bara plutitoare atingerea ar cădea pe ea sau pe butoanele telefonului
  return bar && n !== bar && mid(n)[1] > bar.box[1] - 40 ? undefined : n;
};
if (cmd === "absent") {
  let nodes = dump(); // un dump eșuat nu dovedește nimic
  for (let i = 0; i < 5 && !nodes.length; i++) { await sleep(800); nodes = dump(); }
  if (!nodes.length) { console.error(`fără dump, nu pot spune că lipsește: ${arg}`); process.exit(1); }
  const n = pick(nodes); if (n) { console.error(`încă pe ecran: ${arg}`); process.exit(1); } process.exit(0); }
const show = (nodes, out) => { for (const n of nodes) if (n.text || n.desc) out(`${n.cls} [${n.box}] text="${n.text}" desc="${n.desc}"`); };
if (cmd === "texts") { let nodes = dump(); for (let i = 0; i < 5 && !nodes.length; i++) { await sleep(800); nodes = dump(); } show(nodes, console.log); process.exit(nodes.length ? 0 : 1); }
if (cmd === "taps") {
  for (let i = 0; i < 10; i++) {
    const all = dump(), at = [arg, ...flags].map((t) => all.find((n) => n.text === t));
    if (at.every(Boolean)) { adb("shell", at.map((n) => `input tap ${mid(n).join(" ")}`).join("; ")); process.exit(0); }
    await sleep(800);
  }
  console.error(`nu am găsit toate: ${[arg, ...flags].join(" ")}`); show(dump(), console.error); process.exit(1);
}
let anr = 0;
for (let i = 0; i < (flags.includes("--once") ? 1 : 25); i++) {
  const all = dump();
  // ANR al lansatorului pe emulator; un ANR al aplicației LaTimp nu se închide aici (poarta din android-shots.sh îl prinde în logcat)
  const w = all.some((x) => /isn't responding/.test(x.text) && !/latimp/i.test(x.text)) && all.find((x) => x.text === "Wait");
  if (w && anr++ < 10) { tap(mid(w)); await sleep(1000); i--; continue; } // ANR-ul nu consumă încercările (cel mult 10 ori)
  const n = pick(all.filter((x) => x.box[2] > x.box[0] && x.box[3] > x.box[1])); // un nod ieșit cu totul din ecran poate avea marginile 0: atingerea lui ar cădea în colț
  if (n) { const c = mid(n); if (!["find", "card", "front"].includes(cmd) && !flags.includes("--dry")) tap(c); console.log(flags.includes("--box") ? n.box.join(" ") : flags.includes("--text") ? n.text || n.desc : c.join(" ") + (cmd === "front" ? " " + [n, ...all.filter((o) => o !== n && o.text && o.box[0] >= n.box[0] - 5 && o.box[0] < n.box[0] + 0.72 * Math.max(...all.map((z) => z.box[2])) && o.box[1] >= n.box[1] - 10 && o.box[1] < n.box[1] + 430)].map((o) => o.text).join(" / ").replace(/\n/g, " ") : "")); process.exit(0); }
  if (i >= 3 && (scroll || cmd === "more" || cmd === "tapin")) adb("shell", "input", "swipe", "540", "1700", "540", "1000", "600"); // încet: cu avânt ar sări peste un card întreg
  await sleep(800);
}
console.error(`nu am găsit: ${cmd} ${arg}`);
if (!flags.includes("--once")) show(dump(), console.error);
process.exit(1);
