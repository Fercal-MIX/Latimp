// LaTimp: trimite memento-urile ajunse la oră ca notificări push (web push, VAPID) și, dacă utilizatorul a ales, pe e-mail.
// Apelat la 5 minute de pg_cron, cu antetul x-cron-secret (cheia din Vault). Nu cere token de utilizator.
// E-mailul pornește doar cu secretele SMTP_USER și SMTP_PASS și cu app.mail_rem.on = true în panou.
import { createClient } from "npm:@supabase/supabase-js@2.45.4";
import webpush from "npm:web-push@3.6.7";
import nodemailer from "npm:nodemailer@7.0.7";

const json = (b: unknown, s = 200) => new Response(JSON.stringify(b), { status: s, headers: { "Content-Type": "application/json" } });
const BASE = "https://fercal-mix.github.io/Latimp/";
const ACT_RO: Record<string, string> = { p: "Am plătit", r: "Am reînnoit", f: "Am făcut", g: "Gata" };
const ACT_EN: Record<string, string> = { p: "Paid", r: "Renewed", f: "Done", g: "Done" };
// aceeași semnătură ca în funcția unsubscribe (cheia de serviciu, „unsub:” + id)
async function unsubToken(uid: string, key: string): Promise<string> {
  const k = await crypto.subtle.importKey("raw", new TextEncoder().encode(key), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const s = new Uint8Array(await crypto.subtle.sign("HMAC", k, new TextEncoder().encode("unsub:" + uid)));
  return btoa(String.fromCharCode(...s)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "").slice(0, 32);
}
// Firebase Cloud Messaging (aplicația din magazine): cheia contului de serviciu stă doar în secretul FCM_SERVICE_ACCOUNT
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
    if (!r.ok) { console.error("fcm auth", r.status); return null; }
    return (await r.json()).access_token || null;
  } catch (e) { console.error("fcm auth", String(e).slice(0, 200)); return null; }
}
const esc = (s: string) => s.replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]!));

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "method" }, 405);
  const url = Deno.env.get("SUPABASE_URL"), key = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !key) return json({ error: "config" }, 500);
  const db = createClient(url, key, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: cfg, error: ce } = await db.rpc("push_config");
  if (ce || !cfg?.priv || !cfg?.pub || !cfg?.cron) return json({ error: "keys" }, 500);
  if (req.headers.get("x-cron-secret") !== cfg.cron) return json({ error: "unauthorized" }, 401);
  webpush.setVapidDetails("https://fercal-mix.github.io/Latimp/", cfg.pub, cfg.priv);

  // verificare din server (cu același secret): există cheia Firebase și primește Google un token cu ea?
  const ask = await req.json().catch(() => ({})) as { check?: string };
  if (ask.check === "fcm") {
    let sa: SA | null = null;
    try { const j = Deno.env.get("FCM_SERVICE_ACCOUNT"); if (j) sa = JSON.parse(j); } catch { return json({ secret: "invalid_json" }); }
    if (!sa?.private_key || !sa.client_email || !sa.project_id) return json({ secret: sa ? "incomplete" : "missing" });
    return json({ secret: "ok", project: sa.project_id, auth: !!(await fcmAccess(sa)) });
  }
  const now = new Date();
  // rândurile sunt marcate ca trimise când sunt luate: o rulare oprită la mijloc nu le mai retrimite, două rulări nu iau același rând
  const { data: due, error: de } = await db.rpc("claim_reminders", { p_limit: 300 });
  if (de) return json({ error: "query" }, 500);
  if (!due?.length) return json({ ok: true, due: 0, sent: 0 });

  const users = [...new Set(due.map((r) => r.user_id))];
  const { data: subs } = await db.from("push_subs").select("id,user_id,endpoint,p256dh,auth,fails,lang").in("user_id", users);
  let sent = 0, gone = 0, mailed = 0;
  const okIds: number[] = [], okSubs: number[] = [], goneSubs: number[] = [], failSubs: { id: number; fails: number }[] = [];
  const jobs: (() => Promise<void>)[] = [];
  for (const r of due) {
    // eticheta „lt-<timp>~<id termen>~<p|r|f|g>” spune ce termen deschide notificarea și ce buton are („Am plătit” etc.)
    const m = /~([A-Za-z0-9_-]{3,40})(?:~([prfg]))?$/.exec(r.tag || "");
    const it = m?.[1] || "", act = m?.[2] || "";
    const link = BASE + "?from=push" + (it ? "&it=" + encodeURIComponent(it) : "");
    for (const s of (subs || []).filter((s) => s.user_id === r.user_id)) {
      const en = s.lang === "en";
      const actions = act ? [{ action: "done", title: (en ? ACT_EN : ACT_RO)[act] }] : [];
      // câmpurile de sus le citește service worker-ul; „notification” e formatul declarativ (Safari 18.4+), care se afișează și fără service worker
      const payload = JSON.stringify({ title: r.title, body: r.body, tag: r.tag || ("r" + r.id), url: link, it, actions,
        web_push: 8030, notification: { title: r.title, body: r.body, navigate: link, tag: r.tag || ("r" + r.id), lang: en ? "en" : "ro" } });
      jobs.push(async () => {
        try {
          await webpush.sendNotification({ endpoint: s.endpoint, keys: { p256dh: s.p256dh, auth: s.auth } }, payload, { TTL: 6 * 3600, urgency: "normal" });
          sent++; okIds.push(r.id); okSubs.push(s.id);
        } catch (e) {
          const code = (e as { statusCode?: number }).statusCode || 0;
          if (code === 404 || code === 410) { gone++; goneSubs.push(s.id); } else failSubs.push({ id: s.id, fails: (s.fails || 0) + 1 });
        }
      });
    }
  }
  // telefoanele cu aplicația din magazine (FCM), doar dacă secretul există
  let fcmSa: SA | null = null;
  try { const j = Deno.env.get("FCM_SERVICE_ACCOUNT"); if (j) fcmSa = JSON.parse(j); } catch { console.error("fcm secret invalid"); }
  const goneTok: string[] = [], okTok: string[] = [];
  let fcmSent = 0;
  if (fcmSa?.private_key && fcmSa.client_email && fcmSa.project_id) {
    const { data: toks } = await db.from("fcm_tokens").select("token,user_id").in("user_id", users);
    if (toks?.length) {
      const at = await fcmAccess(fcmSa);
      if (at) for (const r of due) {
        const m = /~([A-Za-z0-9_-]{3,40})/.exec(r.tag || "");
        for (const t of toks.filter((x) => x.user_id === r.user_id)) {
          jobs.push(async () => {
            try {
              const res = await fetch(`https://fcm.googleapis.com/v1/projects/${fcmSa!.project_id}/messages:send`, {
                method: "POST", headers: { Authorization: "Bearer " + at, "Content-Type": "application/json" },
                body: JSON.stringify({ message: { token: t.token, notification: { title: r.title, body: r.body },
                  data: { tag: String(r.tag || ""), it: m?.[1] || "" },
                  android: { priority: "HIGH", ttl: "21600s", notification: { tag: String(r.tag || "r" + r.id), color: "#1c7752" } } } }),
              });
              if (res.ok) { fcmSent++; okIds.push(r.id); okTok.push(t.token); }
              else { const b = await res.text(); if (res.status === 404 || /UNREGISTERED|INVALID_ARGUMENT/.test(b)) goneTok.push(t.token); else console.error("fcm", res.status, b.slice(0, 200)); }
            } catch (e) { console.error("fcm send", String(e).slice(0, 200)); }
          });
        }
      }
    }
  }
  for (let i = 0; i < jobs.length; i += 20) await Promise.all(jobs.slice(i, i + 20).map((f) => f()));
  if (okTok.length) await db.from("fcm_tokens").update({ last_ok: now.toISOString(), fails: 0 }).in("token", [...new Set(okTok)]);
  if (goneTok.length) await db.from("fcm_tokens").delete().in("token", [...new Set(goneTok)]);
  const uniq = <T>(a: T[]) => [...new Set(a)];
  if (okSubs.length) await db.from("push_subs").update({ last_ok: now.toISOString(), fails: 0 }).in("id", uniq(okSubs));
  if (goneSubs.length) await db.from("push_subs").delete().in("id", uniq(goneSubs));
  for (const f of failSubs) await db.from("push_subs").update({ fails: f.fails }).eq("id", f.id);

  // e-mail: un singur mesaj pe utilizator la fiecare rulare, cu toate memento-urile lui ajunse la oră
  const su = Deno.env.get("SMTP_USER"), sp = Deno.env.get("SMTP_PASS");
  const { data: appRow } = await db.from("app_config").select("value").eq("key", "app").maybeSingle();
  const mailOn = !!su && !!sp && (appRow?.value as { mail_rem?: { on?: boolean } } | null)?.mail_rem?.on === true;
  let toMail = due.filter((r) => r.mail);
  if (toMail.length) {
    const { data: off } = await db.from("mail_optout").select("user_id").in("user_id", [...new Set(toMail.map((r) => r.user_id))]);
    const o = new Set((off || []).map((x) => x.user_id));
    toMail = toMail.filter((r) => !o.has(r.user_id));
  }
  if (mailOn && toMail.length) {
    const tr = nodemailer.createTransport({
      host: Deno.env.get("SMTP_HOST") || "smtp.gmail.com", port: Number(Deno.env.get("SMTP_PORT") || 465), secure: true,
      auth: { user: su, pass: sp },
    });
    const by = new Map<string, typeof toMail>();
    for (const r of toMail) by.set(r.user_id, [...(by.get(r.user_id) || []), r]);
    for (const [uid, list] of by) {
      try {
        const { data: u } = await db.auth.admin.getUserById(uid);
        const to = u?.user?.email;
        if (!to) continue;
        const tk = await unsubToken(uid, key);
        const unsubPage = `${BASE}dezabonare.html?u=${uid}&t=${tk}`;
        const unsubPost = `${url}/functions/v1/unsubscribe?u=${uid}&t=${tk}`;
        // fără linii noi sau caractere de control în subiect: textul vine din agenda utilizatorului (injecție în antete)
        const one = (t: string) => Array.from(String(t || "")).map((c) => { const n = c.charCodeAt(0); return n < 32 || n === 127 || n === 0x2028 || n === 0x2029 ? " " : c; }).join("").replace(/ +/g, " ").trim();
        const subject = list.length === 1 ? one(`${list[0].title}: ${list[0].body}`).slice(0, 140) : `LaTimp: ${list.length} memento-uri`;
        const text = list.map((r) => `${r.title}\n${r.body}`).join("\n\n") +
          "\n\nDeschide LaTimp: " + BASE + "\nNu mai vrei memento-uri pe e-mail? Dezabonează-te: " + unsubPage;
        const html = `<div style="font-family:system-ui,sans-serif;font-size:16px;line-height:1.5;color:#1b1f16">` +
          list.map((r) => `<p style="margin:0 0 14px"><b>${esc(r.title)}</b><br>${esc(r.body)}</p>`).join("") +
          `<p style="margin:18px 0 0"><a href="https://fercal-mix.github.io/Latimp/" style="color:#11523a;font-weight:700">Deschide LaTimp</a></p>` +
          `<p style="margin:14px 0 0;font-size:13px;color:#5c6253">Primești acest e-mail pentru că ai pornit memento-urile pe e-mail în LaTimp. <a href="${unsubPage}" style="color:#5c6253">Dezabonează-te</a></p></div>`;
        await tr.sendMail({ from: { name: "LaTimp", address: su! }, to, subject, text, html,
          headers: { "List-Unsubscribe": `<${unsubPost}>`, "List-Unsubscribe-Post": "List-Unsubscribe=One-Click" } });
        mailed++;
        for (const r of list) okIds.push(r.id);
      } catch (e) { console.error("mail", String(e).slice(0, 200)); }
    }
  }
  // ajuns pe cel puțin un telefon: folosit în panou (timpul până la primul memento livrat)
  const del = uniq(okIds);
  for (let i = 0; i < del.length; i += 200) await db.from("reminders").update({ delivered: true }).in("id", del.slice(i, i + 200));
  if (del.length) await db.rpc("note_delivered", { p_users: uniq(due.filter((r) => del.includes(r.id)).map((r) => r.user_id)) });
  return json({ ok: true, due: due.length, sent, gone, mailed, fcm: fcmSent });
});
