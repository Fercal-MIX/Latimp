// LaTimp: dezabonarea de la memento-urile pe e-mail, dintr-un clic, fără cont deschis.
// Linkul din e-mail are u (id-ul contului) și t (semnătură HMAC făcută de send-reminders cu aceeași cheie).
// Acceptă POST (pagina dezabonare.html și antetul List-Unsubscribe-Post, RFC 8058). GET nu schimbă nimic,
// ca un scaner de linkuri din căsuța de e-mail să nu dezaboneze pe nimeni.
import { createClient } from "npm:@supabase/supabase-js@2.45.4";

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const json = (b: unknown, s = 200) => new Response(JSON.stringify(b), { status: s, headers: { ...CORS, "Content-Type": "application/json" } });

async function unsubToken(uid: string, key: string): Promise<string> {
  const k = await crypto.subtle.importKey("raw", new TextEncoder().encode(key), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const s = new Uint8Array(await crypto.subtle.sign("HMAC", k, new TextEncoder().encode("unsub:" + uid)));
  return btoa(String.fromCharCode(...s)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "").slice(0, 32);
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });
  if (req.method !== "POST") return json({ ok: false, err: "method" }, 405);
  const url = Deno.env.get("SUPABASE_URL"), sk = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !sk) return json({ ok: false, err: "config" }, 500);
  const q = new URL(req.url).searchParams;
  let u = q.get("u") || "", t = q.get("t") || "";
  if (!u || !t) {
    try { const b = await req.json(); u = String(b.u || ""); t = String(b.t || ""); } catch { /* corp de formular RFC 8058: parametrii sunt în URL */ }
  }
  if (!/^[0-9a-f-]{36}$/.test(u) || t.length !== 32) return json({ ok: false, err: "link" }, 400);
  const good = await unsubToken(u, sk);
  let diff = 0;
  for (let i = 0; i < 32; i++) diff |= good.charCodeAt(i) ^ t.charCodeAt(i);
  if (diff) return json({ ok: false, err: "link" }, 400);
  const db = createClient(url, sk, { auth: { persistSession: false, autoRefreshToken: false } });
  const { error } = await db.from("mail_optout").upsert({ user_id: u, at: new Date().toISOString() });
  if (error) {
    // contul a fost șters între timp: nu mai avem cui trimite, deci e tot „dezabonat”
    if (error.code === "23503") return json({ ok: true });
    console.error("unsub", error.message);
    return json({ ok: false, err: "db" }, 500);
  }
  return json({ ok: true });
});
