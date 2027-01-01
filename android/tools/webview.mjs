// Rulează o expresie în pagina aplicației Capacitor, prin DevTools: node webview.mjs <port> <expresie JS>. Scrie ce întoarce; iese cu eroare dacă aruncă.
// Cere `adb forward tcp:<port> localabstract:webview_devtools_remote_<pid>` făcut înainte.
import { pathToFileURL } from "node:url";
export async function run(port, expression) {
  let target;
  for (let i = 0; i < 60 && !target; i++) { // pagina Capacitor poate apărea târziu
    try {
      const list = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
      target = list.find((t) => t.type === "page" && t.webSocketDebuggerUrl);
    } catch {}
    if (!target) await new Promise((r) => setTimeout(r, 1000));
  }
  if (!target) throw new Error("nicio pagină WebView pe DevTools");
  const ws = new WebSocket(target.webSocketDebuggerUrl);
  try {
    const out = await new Promise((resolve, reject) => {
      setTimeout(() => reject(new Error("timeout DevTools")), 20000).unref();
      ws.onerror = () => reject(new Error("eroare WebSocket"));
      ws.onopen = () => ws.send(JSON.stringify({ id: 1, method: "Runtime.evaluate", params: { expression, awaitPromise: true } }));
      ws.onmessage = (m) => { const d = JSON.parse(m.data); if (d.id === 1) resolve(d); };
    });
    if (out.error || out.result?.exceptionDetails) throw new Error(JSON.stringify(out));
    return out.result.result.value;
  } finally { ws.close(); }
}
if (import.meta.url === pathToFileURL(process.argv[1]).href) console.log(await run(process.argv[2], process.argv[3]));
