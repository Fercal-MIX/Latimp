// LaTimp: trimite o alertă administratorilor (notificare pe telefon prin FCM, notificare în browser, e-mail).
// Apelat doar din baza de date (private.alert), cu antetul x-cron-secret din Vault.
// Adresele care nu mai există (telefon reinstalat, browser dezabonat) se șterg singure.
import { createClient } from "npm:@supabase/supabase-js@2.45.4";
import webpush from "npm:web-push@3.6.7";
import nodemailer from "npm:nodemailer@7.0.7";

const json = (b: unknown, s = 200) => new Response(JSON.stringify(b), { status: s, headers: { "Content-Type": "application/json" } });
const ADMIN = "https://fercal-mix.github.io/Latimp/admin.html";
type SA = { client_email: string; private_key: string; project_id: string };
const b64u = (b: Uint8Array) => btoa(String.fromCharCode(...b)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
async function fcmAccess(sa: SA): Promise<string | null> {
  try {
    const now = Math.floor(Date.now() / 1000), enc = new TextEncoder();
    const head = b64u(enc.encode(JSON.stringify({ alg: "RS256", typ: "JWT" })));
    const claim = b64u(enc.encode(JSON.stringify({ iss: sa.client_email, scope: "https://www.googleapis.com/auth/firebase.messaging", aud: "https://oauth2.googleapis.com/token", iat: now, exp: now + 3600 })));
    const der = Uint8Array.from(atob(sa.private_key.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "")), (c) => c.charCodeAt(0));
    const key = await crypto.subtle.importKey("pkcs8", der, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
    const sig = new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, enc.encode(head + "." + claim)));
    const r = await fetch("https://oauth2.googleapis.com/token", { method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion: head + "." + claim + "." + b64u(sig) }) });
    return r.ok ? (await r.json()).access_token || null : null;
  } catch { return null; }
}
const esc = (s: string) => s.replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]!));
const one = (t: string) => Array.from(String(t || "")).map((c) => { const n = c.charCodeAt(0); return n < 32 || n === 127 ? " " : c; }).join("").replace(/ +/g, " ").trim();

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "method" }, 405);
  const url = Deno.env.get("SUPABASE_URL")!, key = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const db = createClient(url, key, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: cfg } = await db.rpc("push_config");
  if (!cfg?.cron || req.headers.get("x-cron-secret") !== cfg.cron) return json({ error: "unauthorized" }, 401);
  const a = await req.json().catch(() => ({})) as { id?: number; kind?: string; title?: string; body?: string };
  const title = "⚠️ LaTimp: " + one(a.title || "Alertă").slice(0, 100);
  const body = one(a.body || "").slice(0, 400);
  const { data: adm } = await db.from("admins").select("user_id");
  const ids = (adm || []).map((x) => x.user_id);
  if (!ids.length) return json({ ok: false, why: "no admins" });
  const out = { fcm: 0, web: 0, mail: 0, removed: 0, errors: [] as string[] };
  // 1. telefonul (aplicația din Google Play)
  try {
    const sa = JSON.parse(Deno.env.get("FCM_SERVICE_ACCOUNT") || "null") as SA | null;
    const { data: toks } = await db.from("fcm_tokens").select("token").in("user_id", ids);
    if (sa?.private_key && toks?.length) {
      const at = await fcmAccess(sa);
      if (at) for (const t of toks) {
        const r = await fetch(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, { method: "POST", headers: { Authorization: "Bearer " + at, "Content-Type": "application/json" },
          body: JSON.stringify({ message: { token: t.token, notification: { title, body }, data: { tag: "alert-" + (a.id || 0), url: ADMIN },
            android: { priority: "HIGH", notification: { tag: "alert-" + (a.kind || "x"), color: "#b03d0b" } } } }) });
        if (r.ok) out.fcm++;
        else { const b = await r.text(); out.errors.push("fcm " + r.status);
          if (r.status === 404 || /UNREGISTERED/.test(b)) { await db.from("fcm_tokens").delete().eq("token", t.token); out.removed++; } }
      }
    }
  } catch (e) { out.errors.push("fcm " + String(e).slice(0, 80)); }
  // 2. browserul (notificări web)
  try {
    if (cfg.pub && cfg.priv) {
      webpush.setVapidDetails("https://fercal-mix.github.io/Latimp/", cfg.pub, cfg.priv);
      const { data: subs } = await db.from("push_subs").select("id,endpoint,p256dh,auth").in("user_id", ids);
      for (const s of subs || []) {
        try {
          await webpush.sendNotification({ endpoint: s.endpoint, keys: { p256dh: s.p256dh, auth: s.auth } },
            JSON.stringify({ title, body, tag: "alert-" + (a.kind || "x"), url: ADMIN, web_push: 8030, notification: { title, body, navigate: ADMIN, tag: "alert-" + (a.kind || "x") } }), { TTL: 3600, urgency: "high" });
          out.web++;
        } catch (e) {
          const code = (e as { statusCode?: number }).statusCode || 0; out.errors.push("web " + (code || "?"));
          if (code === 404 || code === 410) { await db.from("push_subs").delete().eq("id", s.id); out.removed++; }
        }
      }
    }
  } catch (e) { out.errors.push("web " + String(e).slice(0, 80)); }
  // 3. e-mail (dacă sunt setate SMTP_USER și SMTP_PASS)
  try {
    const su = Deno.env.get("SMTP_USER"), sp = Deno.env.get("SMTP_PASS");
    if (su && sp) {
      const tr = nodemailer.createTransport({ host: Deno.env.get("SMTP_HOST") || "smtp.gmail.com", port: Number(Deno.env.get("SMTP_PORT") || 465), secure: true, auth: { user: su, pass: sp } });
      for (const id of ids) {
        const { data: u } = await db.auth.admin.getUserById(id);
        const to = u?.user?.email; if (!to) continue;
        await tr.sendMail({ from: { name: "LaTimp alerte", address: su }, to, subject: title, text: body + "\n\nPanoul de administrare: " + ADMIN,
          html: `<div style="font-family:system-ui,sans-serif;font-size:15px;color:#1b1f16"><p><b>${esc(title)}</b></p><p>${esc(body)}</p><p><a href="${ADMIN}" style="color:#11523a;font-weight:700">Deschide panoul de administrare</a></p></div>` });
        out.mail++;
      }
    } else out.errors.push("mail: lipsesc SMTP_USER/SMTP_PASS");
  } catch (e) { out.errors.push("mail " + String(e).slice(0, 80)); }
  return json({ ok: out.fcm + out.web + out.mail > 0, ...out });
});
