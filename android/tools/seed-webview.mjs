// Scrie starea de test în localStorage-ul aplicației Capacitor prin DevTools: node seed-webview.mjs <port>
// Cere `adb forward tcp:<port> localabstract:webview_devtools_remote_<pid>` făcut înainte.
const port = process.argv[2];
if (!port) { console.error("usage: seed-webview.mjs <port>"); process.exit(2); }
const state = {
  items: [
    { id: "t1", g: "sub", t: "sub", n: "Netflix", c: "m", p: 40, d: "2027-01-05" },
    { id: "t2", g: "auto", t: "itp", n: "Dacia", auto: true, rep: 24, d: "2027-03-01" },
  ],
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
