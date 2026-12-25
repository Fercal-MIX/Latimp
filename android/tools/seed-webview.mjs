// Scrie starea de test în localStorage-ul aplicației Capacitor prin DevTools: node seed-webview.mjs <port> <adresa serverului fals> <secunda memento-ului> <ora memento-urilor, HH:MM> [PIN]
// Cere `adb forward tcp:<port> localabstract:webview_devtools_remote_<pid>` făcut înainte.
// Contul din aplicația veche: `latimp.auth` cu token expirat și baza de sincronizare; serverul fals primește rândul schimbat „în altă parte”.
// Memento-urile le programează chiar aplicația veche (`natSched`, prin pluginul ei): „Buletin” e amânat până la secunda cerută, celelalte vin la ora cerută. Înregistrarea la Firebase, cerută fără rețea, doar lasă pe telefon fișierul ei.
// Cu [PIN]: aplicația veche își scrie întâi widgetul, prin pluginul ei, apoi primește PIN-ul și o încercare greșită, prin tastatura ei. PIN-ul se pune fără `lockPut`, care de la 1.41 ascunde titlurile:
// așa arată un telefon cu PIN și cu widgetul scris de o versiune mai veche.
const [port, fake, ring, hour, pin] = process.argv.slice(2);
if (!port || !fake || !ring || !/^\d\d:\d\d$/.test(hour)) { console.error("usage: seed-webview.mjs <port> <fake-url> <seconds> <HH:MM> [pin]"); process.exit(2); }
// Aceleași date ca android/docs/ref/refshots.py (date relative la azi), plus „Vaccin” (expirat), ca Agenda să se compare cu referința.
const d = (n) => { const t = new Date(); t.setDate(t.getDate() + n); return t.toISOString().slice(0, 10); };
const state = {
  items: [
    { id: "a1", g: "sub", t: "sub", n: "Netflix", p: 40, c: "m", d: d(5) },
    { id: "a2", g: "sub", t: "sub", n: "Spotify", p: 26, c: "m", d: d(7) },
    { id: "a3", g: "auto", t: "itp", n: "Dacia", d: d(29), rep: 24 },
    { id: "a4", g: "per", t: "zi", n: "Ana", d: d(11), rep: 12, auto: true },
    { id: "a5", g: "sub", t: "sub", n: "iCloud", p: 120, c: "y", d: d(-2) },
    { id: "den6666", g: "per", t: "prog", n: "Dentist", d: d(1) }, // primul din memento-ul de la ora cerută; id lung, ca atingerea lui să-l deschidă (`remTagX`)
    { id: "a7", g: "auto", t: "rca", n: "Dacia", d: d(60), rep: 12 },
    // Singurul termen expirat care rămâne expirat: abonamentele (iCloud) și termenele automate se rostogolesc la preluare, deci doar acesta aprinde „!” roșu pe insulă (2c, proba insulei).
    { id: "a8", g: "per", t: "prog", n: "Vaccin", d: d(-3) },
    // Pentru cont, departe în viitor ca să nu atingă pașii de dinainte: primul e redenumit în cont, al doilea șters din cont.
    { id: "bul9999", g: "per", t: "prog", n: "Buletin", d: d(200), snz: new Date(ring * 1000).toISOString() },
    { id: "a10", g: "per", t: "prog", n: "Pasaport", d: d(210) },
  ],
  nt: { d: 7, h: hour, ask: "x", push: true },
  acct: { p: "email", e: "ana@test.ro", n: "", at: Date.now() - 86400000, v: true },
  fam: { code: "PROBA-COD-FAMILIE", who: "Ana" }, // nu are voie să ajungă pe server
  at: Date.now() - 60000,
};
const { fam, ...synced } = state; // `sbUp`: ce ținea site-ul drept ultima versiune sincronizată
const remote = { ...synced, items: synced.items.filter((i) => i.id !== "a10").map((i) => (i.id === "bul9999" ? { ...i, n: "Buletin nou" } : i)) };
const auth = { access_token: "at-proba-veche", refresh_token: "rt-proba-semanat", token_type: "bearer", expires_in: 3600, expires_at: Math.floor(Date.now() / 1000) - 3600, user: { id: "u-ana", email: "ana@test.ro" } };
const seeded = await fetch(`${fake}/_seed`, { method: "POST", body: JSON.stringify({ rev: 5, state: remote, refresh: auth.refresh_token }) });
if (!seeded.ok) { console.error("serverul fals nu a primit rândul"); process.exit(1); }
const entries = { "buzunar.v2": state, "latimp.auth": auth, "latimp.sbase:u-ana": { rev: 4, s: synced }, "latimp.proba": 1, "latimp.ln": 1 }; // latimp.ln: notificările pornite pe acest telefon
const salt = "0123456789abcdef0123456789abcdef";
const lock = !pin ? "" : `save(); await new Promise((r) => setTimeout(r, 3000)); localStorage.setItem("latimp.lock", JSON.stringify({ s: "${salt}", h: await pinHash("${pin}", "${salt}"), b: false, t: 0 })); LKF = { n: 0, t: 0, k: 0 }; lockShow("lock"); for (const k of "0000") await lockKey(k); if (LKF.n !== 1) throw new Error("încercarea greșită nu s-a numărat");`;
const expr = `(async () => { ${Object.entries(entries).map(([k, v]) => `localStorage.setItem(${JSON.stringify(k)}, ${JSON.stringify(JSON.stringify(v))})`).join(";")}; S = mig(JSON.parse(localStorage.getItem("buzunar.v2"))); await Capacitor.Plugins.PushNotifications.register(); const n = await natSched(); if (!(n > 0)) throw new Error("natSched: " + n); ${lock} return localStorage.getItem("buzunar.v2") })()`;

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
  ws.onopen = () => ws.send(JSON.stringify({ id: 1, method: "Runtime.evaluate", params: { expression: expr, awaitPromise: true } }));
  ws.onmessage = (m) => { const d = JSON.parse(m.data); if (d.id === 1) { clearTimeout(t); resolve(d); } };
});
ws.close();
if (out.error || out.result?.exceptionDetails) { console.error(JSON.stringify(out)); process.exit(1); }
console.log(out.result.result.value);
