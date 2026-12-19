// Scrie starea de test în localStorage-ul aplicației Capacitor prin DevTools: node seed-webview.mjs <port>
// Cere `adb forward tcp:<port> localabstract:webview_devtools_remote_<pid>` făcut înainte.
const port = process.argv[2];
if (!port) { console.error("usage: seed-webview.mjs <port>"); process.exit(2); }
// Aceleași date ca android/docs/ref/refshots.py (date relative la azi), plus „Vaccin” (expirat), ca Agenda să se compare cu referința.
const d = (n) => { const t = new Date(); t.setDate(t.getDate() + n); return t.toISOString().slice(0, 10); };
const state = {
  items: [
    { id: "a1", g: "sub", t: "sub", n: "Netflix", p: 40, c: "m", d: d(5) },
    { id: "a2", g: "sub", t: "sub", n: "Spotify", p: 26, c: "m", d: d(7) },
    { id: "a3", g: "auto", t: "itp", n: "Dacia", d: d(29), rep: 24 },
    { id: "a4", g: "per", t: "zi", n: "Ana", d: d(11), rep: 12, auto: true },
    { id: "a5", g: "sub", t: "sub", n: "iCloud", p: 120, c: "y", d: d(-2) },
    { id: "a6", g: "per", t: "prog", n: "Dentist", d: d(1) },
    { id: "a7", g: "auto", t: "rca", n: "Dacia", d: d(60), rep: 12 },
    // Singurul termen expirat care rămâne expirat: abonamentele (iCloud) și termenele automate se rostogolesc la preluare, deci doar acesta aprinde „!” roșu pe insulă (2c, proba insulei).
    { id: "a8", g: "per", t: "prog", n: "Vaccin", d: d(-3) },
  ],
  nt: { d: 7, h: "09:00", ask: "x" },
};
const expr = `localStorage.setItem("buzunar.v2", ${JSON.stringify(JSON.stringify(state))}); localStorage.setItem("latimp.proba", "1"); localStorage.getItem("buzunar.v2")`;

let target;
for (let i = 0; i < 60 && !target; i++) { // pagina Capacitor poate apărea târziu
  try {
    const list = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
    target = list.find((t) => t.type === "page" && t.webSocketDebuggerUrl);
  } catch {}
  if (!target) await new Promise((r) => setTimeout(r, 1000));
}
if (!target) { console.error("nicio pagină WebView pe DevTools"); process.exit(1); }

const ws = new WebSocket(target.webSocketDebuggerUrl);
const out = await new Promise((resolve, reject) => {
  const t = setTimeout(() => reject(new Error("timeout DevTools")), 20000);
  ws.onerror = () => reject(new Error("eroare WebSocket"));
  ws.onopen = () => ws.send(JSON.stringify({ id: 1, method: "Runtime.evaluate", params: { expression: expr } }));
  ws.onmessage = (m) => { const d = JSON.parse(m.data); if (d.id === 1) { clearTimeout(t); resolve(d); } };
});
ws.close();
if (out.error || out.result?.exceptionDetails) { console.error(JSON.stringify(out)); process.exit(1); }
console.log(out.result.result.value);
