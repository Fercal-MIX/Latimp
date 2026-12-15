// LaTimp: test de încărcare (temporar). Pornește doar cu x-cron-secret (din Vault), apelat din baza de date prin pg_net.
// mode "signup": N utilizatori noi în aceeași secundă (creare cont + confirmare + primii pași din aplicație), apoi șterge tot.
// mode "bot": un singur cont trimite foarte multe cereri la rând, ca un robot; arată câte trec și câte sunt oprite.
import { createClient } from "npm:@supabase/supabase-js@2.45.4";

const json = (b: unknown, s = 200) => new Response(JSON.stringify(b), { status: s, headers: { "Content-Type": "application/json" } });
const URL_ = Deno.env.get("SUPABASE_URL")!;
const SR = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
const SECRET = (() => { try { return JSON.parse(Deno.env.get("SUPABASE_SECRET_KEYS") || "{}").default || SR; } catch { return SR; } })();
const PUB = (() => { try { return JSON.parse(Deno.env.get("SUPABASE_PUBLISHABLE_KEYS") || "{}").default || Deno.env.get("SUPABASE_ANON_KEY"); } catch { return Deno.env.get("SUPABASE_ANON_KEY"); } })();

type Stat = { ok: number; fail: number; ms: number[]; err: Record<string, number> };
const S: Record<string, Stat> = {};
function rec(step: string, ok: boolean, ms: number, err?: string) {
  const s = (S[step] ||= { ok: 0, fail: 0, ms: [], err: {} });
  if (ok) s.ok++; else { s.fail++; const k = (err || "?").slice(0, 120); s.err[k] = (s.err[k] || 0) + 1; }
  s.ms.push(ms);
}
const pct = (a: number[], p: number) => { if (!a.length) return 0; const b = [...a].sort((x, y) => x - y); return Math.round(b[Math.min(b.length - 1, Math.floor(p * b.length))]); };
function summary() {
  const o: Record<string, unknown> = {};
  for (const [k, s] of Object.entries(S)) o[k] = { ok: s.ok, fail: s.fail, p50: pct(s.ms, 0.5), p95: pct(s.ms, 0.95), max: pct(s.ms, 1), errors: s.err };
  return o;
}
async function step(name: string, f: () => Promise<Response>): Promise<{ ok: boolean; body: any; status: number }> {
  const t = performance.now();
  try {
    const r = await f();
    const txt = await r.text();
    let body: any = txt; try { body = JSON.parse(txt); } catch { /* text */ }
    const ok = r.ok;
    rec(name, ok, performance.now() - t, ok ? undefined : r.status + " " + (body?.code || "") + " " + (body?.message || body?.msg || body?.error_description || body?.error || String(txt)).slice(0, 90));
    return { ok, body, status: r.status };
  } catch (e) {
    rec(name, false, performance.now() - t, "exc " + String(e).slice(0, 100));
    return { ok: false, body: null, status: 0 };
  }
}
const H = (jwt?: string, extra: Record<string, string> = {}) => ({ apikey: PUB!, Authorization: "Bearer " + (jwt || PUB), "Content-Type": "application/json", ...extra });

function stateFor(i: number) {
  const items = Array.from({ length: 25 }, (_, k) => ({ id: "lt" + i + "_" + k, g: k % 3 ? "sub" : "car", t: "x", n: "Termen de probă " + k, d: new Date(Date.now() + (k + 30) * 86400000).toISOString().slice(0, 10), a: 30 + k, cur: "RON" }));
  return { onb: 1, v: 2, items, saved: [], nt: { d: 7, h: "09:00" }, lang: "ro" };
}

async function oneUser(run: string, i: number, domain: string, ipFwd: boolean) {
  const email = `lt-${run}-${i}@${domain}`;
  const ip = `100.${64 + ((i >> 8) & 63)}.${i & 255}.${7 + (i % 200)}`;
  // 1. înscrierea: contul nou (ca la primul cod primit pe e-mail, fără trimiterea e-mailului)
  const g = await step("1_inscriere", () => fetch(URL_ + "/auth/v1/admin/generate_link", { method: "POST", headers: { apikey: SECRET, Authorization: "Bearer " + SECRET, "Content-Type": "application/json" }, body: JSON.stringify({ type: "magiclink", email }) }));
  const uid = g.body?.id || g.body?.user?.id;
  const th = g.body?.properties?.hashed_token || g.body?.hashed_token;
  const vt = g.body?.properties?.verification_type || "email";
  if (!g.ok || !th) return { uid };
  // 2. confirmarea codului -> sesiune (cu ipfwd, fiecare utilizator are propria adresă IP, ca în realitate)
  const v = await step("2_confirmare", () => fetch(URL_ + "/auth/v1/verify", { method: "POST", headers: { apikey: ipFwd ? SECRET : PUB!, "Content-Type": "application/json", ...(ipFwd ? { "sb-forwarded-for": ip } : {}) }, body: JSON.stringify({ type: vt, token_hash: th }) }));
  const jwt = v.body?.access_token;
  if (!jwt) return { uid };
  // 3. ce face aplicația imediat după conectare
  await Promise.all([
    step("3_config", () => fetch(URL_ + "/rest/v1/app_config?select=key,value", { headers: H(jwt) })),
    step("3_acces", () => fetch(URL_ + "/rest/v1/rpc/get_my_access", { method: "POST", headers: H(jwt), body: "{}" })),
    step("3_citire_agenda", () => fetch(URL_ + "/rest/v1/user_state?select=state,rev&user_id=eq." + uid, { headers: H(jwt) })),
  ]);
  await step("4_salvare_agenda", () => fetch(URL_ + "/rest/v1/user_state?on_conflict=user_id", { method: "POST", headers: H(jwt, { Prefer: "resolution=merge-duplicates,return=minimal" }), body: JSON.stringify({ user_id: uid, state: stateFor(i) }) }));
  const rem = Array.from({ length: 10 }, (_, k) => ({ at: new Date(Date.now() + (k + 20) * 86400000).toISOString(), title: "Probă " + k, body: "test", tag: "lt-" + k }));
  await Promise.all([
    step("5_memento", () => fetch(URL_ + "/rest/v1/rpc/set_reminders", { method: "POST", headers: H(jwt), body: JSON.stringify({ p: rem }) })),
    step("5_notificari", () => fetch(URL_ + "/rest/v1/rpc/register_fcm", { method: "POST", headers: H(jwt), body: JSON.stringify({ p_token: "loadtest-token-" + run + "-" + i + "-" + "x".repeat(40), p_platform: "android", p_lang: "ro" }) })),
  ]);
  await step("6_salvare_2", () => fetch(URL_ + "/rest/v1/user_state?on_conflict=user_id", { method: "POST", headers: H(jwt, { Prefer: "resolution=merge-duplicates,return=minimal" }), body: JSON.stringify({ user_id: uid, state: { ...stateFor(i), at: Date.now() } }) }));
  return { uid, jwt };
}

Deno.serve(async (req) => {
  const db = createClient(URL_, SR, { auth: { persistSession: false } });
  const { data: cfg } = await db.rpc("push_config");
  if (!cfg?.cron || req.headers.get("x-cron-secret") !== cfg.cron) return json({ error: "unauthorized" }, 401);
  const o = await req.json().catch(() => ({})) as { mode?: string; n?: number; run?: string; domain?: string; ipfwd?: boolean; burst?: number };
  const n = Math.min(Math.max(o.n || 100, 1), 150), run = (o.run || String(Date.now())).replace(/[^a-z0-9]/gi, "").slice(0, 12), domain = o.domain || "example.com";
  for (const k of Object.keys(S)) delete S[k];
  const t0 = performance.now();
  let users: { uid?: string; jwt?: string }[] = [];
  let bot: unknown = null;
  try {
    if (o.mode === "bot") {
      // un cont, apoi o rafală de cereri trimise cât de repede se poate
      const u = await oneUser(run, 0, domain, !!o.ipfwd); users = [u];
      const burst = Math.min(o.burst || 200, 400);
      const codes: Record<string, number> = {};
      const hit = async (label: string, n: number, mk: (k: number) => Promise<Response>) => {
        await Promise.all(Array.from({ length: n }, (_, k) => (async () => { try { const r = await mk(k); codes[label + " " + r.status] = (codes[label + " " + r.status] || 0) + 1; await r.text(); } catch { codes[label + " exc"] = (codes[label + " exc"] || 0) + 1; } })()));
      };
      const tb = performance.now();
      if (u.jwt) {
        await hit("user_state", burst, (k) => fetch(URL_ + "/rest/v1/user_state?on_conflict=user_id", { method: "POST", headers: H(u.jwt, { Prefer: "resolution=merge-duplicates,return=minimal" }), body: JSON.stringify({ user_id: u.uid, state: { ...stateFor(0), at: k } }) }));
        await hit("redeem_invite", 60, (k) => fetch(URL_ + "/rest/v1/rpc/redeem_invite", { method: "POST", headers: H(u.jwt), body: JSON.stringify({ p_code: "GHICIT" + k }) }));
        await hit("set_reminders", 60, () => fetch(URL_ + "/rest/v1/rpc/set_reminders", { method: "POST", headers: H(u.jwt), body: JSON.stringify({ p: [] }) }));
        await hit("register_fcm", 60, (k) => fetch(URL_ + "/rest/v1/rpc/register_fcm", { method: "POST", headers: H(u.jwt), body: JSON.stringify({ p_token: "loadtest-token-" + run + "-b" + k + "-" + "x".repeat(40) }) }));
      }
      await hit("find_poll_guest(anonim)", 60, (k) => fetch(URL_ + "/rest/v1/rpc/find_poll_guest", { method: "POST", headers: H(), body: JSON.stringify({ p_code: "ZZZZ" + k }) }));
      await hit("app_errors(anonim)", 80, (k) => fetch(URL_ + "/rest/v1/app_errors", { method: "POST", headers: H(undefined, { Prefer: "return=minimal" }), body: JSON.stringify({ message: "loadtest bot " + run + " " + k }) }));
      bot = { burst, codes, ms: Math.round(performance.now() - tb) };
    } else {
      // toți deodată: în aceeași secundă
      users = await Promise.all(Array.from({ length: n }, (_, i) => oneUser(run, i, domain, !!o.ipfwd)));
    }
  } finally {
    // curățenie: conturile de probă și tot ce ține de ele
    const ids = users.map((u) => u.uid).filter(Boolean) as string[];
    const { data: list } = await db.auth.admin.listUsers({ page: 1, perPage: 1000 });
    for (const u of list?.users || []) if (u.email?.startsWith(`lt-${run}-`) && !ids.includes(u.id)) ids.push(u.id);
    const td = performance.now();
    let del = 0; const delErr: string[] = [];
    for (let i = 0; i < ids.length; i += 20) await Promise.all(ids.slice(i, i + 20).map(async (id) => { const { error } = await db.auth.admin.deleteUser(id); if (error) delErr.push(error.message.slice(0, 80)); else del++; }));
    await db.from("fcm_tokens").delete().like("token", "loadtest-token-" + run + "-%");
    await db.from("app_errors").delete().like("message", "loadtest bot " + run + "%");
    const left = ids.length ? (await db.from("user_state").select("user_id", { count: "exact", head: true }).in("user_id", ids)).count : 0;
    const leftRem = ids.length ? (await db.from("reminders").select("id", { count: "exact", head: true }).in("user_id", ids)).count : 0;
    (globalThis as any).__cl = { deleted: del, errors: delErr, left_user_state: left, left_reminders: leftRem, ms: Math.round(performance.now() - td) };
  }
  return json({ run, mode: o.mode || "signup", n, ipfwd: !!o.ipfwd, total_ms: Math.round(performance.now() - t0), steps: summary(), bot, cleanup: (globalThis as any).__cl });
});
