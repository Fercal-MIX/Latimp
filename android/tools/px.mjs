// Compară capturi și filme de pe emulator, cu ffmpeg (proba 3c). Fără bara de sus, unde se schimbă ora.
//   node px.mjs same <a.png> <b.png> [%]              iese 0 dacă diferă cel mult [%] din pixeli (implicit 0.5)
//   node px.mjs hidden <agenda.png> <film|png> [%] [pad.png]  iese 0 dacă în niciun cadru nu se vede mai mult de [%] (implicit 4) din ce e scris și colorat în agenda.png;
//                                                   cu [pad.png], ultimul cadru trebuie să fie ecranul acela: un film care nu a prins deschiderea aplicației nu dovedește nimic
//   node px.mjs seen <agenda.png> <film|png>          invers: iese 0 dacă măcar un cadru o arată aproape toată (dovada că `hidden` are ce prinde)
//   node px.mjs blank <png> [%]                       iese 0 dacă cel mult [%] din pixeli (implicit 2) ies din culoarea dominantă
//   node px.mjs contrast <png> <x> <y> <x2> <y2> <min>  iese 0 dacă pixelii (x, y) și (x2, y2) au între ei contrastul WCAG cel puțin <min> (un buton față de fundalul lui)
//   node px.mjs color <img> <x> <y> <r> <g> <b>        iese 0 dacă pixelul are culoarea asta, cu cel mult 40 diferență pe canal (JPEG)
//   node px.mjs flat <png> <x> <y> <lățime> <înălțime>  iese 0 dacă dreptunghiul are o singură culoare
import { execFileSync } from "node:child_process";
const W = 270, H = 600, TOP = 36, BOTTOM = 36; // un sfert din pixel_6; jos sunt butoanele sistemului
const frames = (f) => {
  const raw = execFileSync("ffmpeg", ["-v", "error", "-i", f, "-vf", `scale=${W}:${H}:flags=area`, ...(f.endsWith(".mp4") ? ["-vsync", "passthrough"] : ["-frames:v", "1"]), "-f", "rawvideo", "-pix_fmt", "rgb24", "-"], { maxBuffer: 1 << 30, stdio: ["ignore", "pipe", "inherit"] });
  const n = W * H * 3; if (!raw.length || raw.length % n) throw new Error(`cadre stricate în ${f}`);
  return Array.from({ length: raw.length / n }, (_, i) => raw.subarray(i * n, (i + 1) * n));
};
const far = (a, i, b, j) => Math.max(Math.abs(a[i] - b[j]), Math.abs(a[i + 1] - b[j + 1]), Math.abs(a[i + 2] - b[j + 2]));
const area = Array.from({ length: W * (H - TOP - BOTTOM) }, (_, k) => (k + W * TOP) * 3);
/** Pixelii care ies clar din culoarea dominantă (hârtia): textul, cardul verde, insignele. */
const ink = (f) => {
  const count = new Map();
  for (const i of area) { const k = (f[i] >> 3) * 1024 + (f[i + 1] >> 3) * 32 + (f[i + 2] >> 3); count.set(k, (count.get(k) ?? 0) + 1); }
  const top = [...count].sort((a, b) => b[1] - a[1])[0][0], paper = [(top >> 10) * 8 + 4, ((top >> 5) & 31) * 8 + 4, (top & 31) * 8 + 4];
  return area.filter((i) => far(f, i, paper, 0) > 60);
};
const at = (px, py) => [...execFileSync("ffmpeg", ["-v", "error", "-i", a, "-vf", `format=rgb24,crop=1:1:${px}:${py}`, "-frames:v", "1", "-f", "rawvideo", "-"])];
const [cmd, a, b, lim, end] = process.argv.slice(2);
/** Partea din pixeli care diferă. */
const other = (p, q) => area.filter((i) => far(p, i, q, i) > 24).length / area.length;
const SAME = 0.5;
const pct = (x) => `${(100 * x).toFixed(2)}%`;
let ok, said;
if (cmd === "blank") {
  const x = ink(frames(a)[0]).length / area.length; ok = x <= Number(b ?? 2) / 100; said = `${a}: ${pct(x)} din ecran are conținut`;
} else if (cmd === "same") {
  const x = other(frames(a)[0], frames(b)[0]);
  ok = x <= Number(lim ?? SAME) / 100; said = `${a} și ${b}: ${pct(x)} din pixeli diferă`;
} else if (cmd === "hidden" || cmd === "seen") {
  const ref = frames(a)[0], marks = ink(ref), film = frames(b);
  if (marks.length < area.length / 50) throw new Error(`${a} e aproape goală, nu dovedește nimic`);
  // un cadru de o singură culoare (voalul gol de sub foaie) nu arată nimic, chiar dacă nimerește griul tastaturii
  const x = film.map((f) => ink(f).length < area.length / 200 ? 0 : marks.filter((i) => far(f, i, ref, i) <= 40).length / marks.length), max = Math.max(...x);
  ok = cmd === "hidden" ? max <= Number(lim ?? 4) / 100 : max > 0.9; said = `${b}: ${film.length} cadre, cel mult ${pct(max)} din ${a} la vedere (cadrul ${x.indexOf(max) + 1}); toate: ${x.map((v) => Math.round(100 * v)).join(" ")}`;
  if (end) { const x = other(film.at(-1), frames(end)[0]); ok &&= x <= SAME / 100; said += `; ultimul cadru față de ${end}: ${pct(x)}`; }
} else if (cmd === "flat") {
  const box = process.argv.slice(4).map(Number), f = execFileSync("ffmpeg", ["-v", "error", "-i", a, "-vf", `format=rgb24,crop=${box[2]}:${box[3]}:${box[0]}:${box[1]}`, "-frames:v", "1", "-f", "rawvideo", "-"], { maxBuffer: 1 << 28 });
  if (f.length !== box[2] * box[3] * 3) throw new Error(`decupaj greșit în ${a}`);
  let max = 0; for (let i = 0; i < f.length; i += 3) max = Math.max(max, far(f, i, f, 0));
  ok = max <= 6; said = `${a}, dreptunghiul ${box}: cea mai mare abatere de culoare ${max}`;
} else if (cmd === "color") {
  const [x, y, ...want] = process.argv.slice(4).map(Number), c = at(x, y);
  ok = far(c, 0, want, 0) <= 40; said = `${a} (${x}, ${y}): rgb(${c}), așteptat rgb(${want})`;
} else if (cmd === "contrast") {
  const [x, y, x2, y2, min] = process.argv.slice(4).map(Number);
  const light = (c) => c.map((v) => v / 255).map((v) => v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4).reduce((t, v, i) => t + v * [0.2126, 0.7152, 0.0722][i], 0);
  const c1 = at(x, y), c2 = at(x2, y2), [hi, lo] = [light(c1), light(c2)].sort((p, q) => q - p), r = (hi + 0.05) / (lo + 0.05);
  ok = r >= min; said = `${a}: rgb(${c1}) pe rgb(${c2}), contrast ${r.toFixed(2)} (cel puțin ${min})`;
} else { console.error("usage: px.mjs same|hidden|seen|blank|contrast|color|flat …"); process.exit(2); }
console.log(`${ok ? "bun" : "PICAT"}: ${said}`);
process.exit(ok ? 0 : 1);
