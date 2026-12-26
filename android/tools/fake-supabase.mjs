// Supabase fals pentru proba pe emulator: node fake-supabase.mjs <port>. Imită doar ce folosesc cloud/Supa.kt și CloudSync.kt.
// Un singur cont. Codul bun e 12345678. Refresh tokenul se rotește: a doua folosire dă 400. Token de acces necunoscut sau expirat: 401.
// Un rând `user_state`: `rev` crește la fiecare UPDATE (ca triggerul real); spre deosebire de el, `fam` NU e șters, ca proba să arate că aplicația nu-l trimite.
// Familia: `family_blobs`, câte un rând pe cont; îl vezi pe al tău și pe cele cu aceeași amprentă ca a rândului tău. Ceilalți membri se pun cu /_family.
// Memento-urile: `set_reminders` cu regulile din private.set_reminders, `register_fcm` și ștergerea tokenului. Nimic nu se trimite: cele ajunse la oră trec doar drept trimise.
// Fără date reale: nimic din producție nu ajunge aici.
// Comenzi pentru script: POST /_seed {rev,state,refresh}, POST /_edit {add,remove,rename}, POST /_down {down}, POST /_fcm {on}, POST /_clock {now}, POST /_family {user_id,group_hash,blob} (fără blob = șters), POST /_seen {text} (câte cereri ale aplicației îl au, oricum ar fi scris: litere mici, liniuță), GET /_family, /_row, /_log, /_tokens, /_reminders, /_phones.
import http from "node:http";

const port = Number(process.argv[2] || 8799);
const USER = { id: "u-ana", email: "ana@test.ro" };
const CODE = "12345678";
const CONFIG = { app: {}, content: {}, fx: { EUR: 5.0, USD: 4.5, GBP: 5.8 } };

let row = null; // {rev, state}
let down = false;
let n = 0;
const access = new Map(); // token -> expiră la (s)
const refresh = new Map(); // token -> folosit deja?
const issued = []; // tokenurile emise sau semănate, ca scriptul să verifice că nu sunt în clar pe telefon
const log = [];
const heard = []; // tot ce a trimis aplicația, doar litere mari și cifre
const plain = (t) => t.toUpperCase().replace(/[^A-Z0-9]/g, "");
let ahead = 0; // ora serverului față de a mașinii: proba mută ora telefonului, iar aplicația face programul trimis după antetul `Date`
const ms = () => Date.now() + ahead;
const now = () => Math.floor(ms() / 1000);
let reminders = []; // {at, title, body, tag, mail, sent}
const family = new Map(); // user_id -> {group_hash, blob}
let phones = []; // {token, platform, lang}

/** private.set_reminders: rândurile din următoarele 10 minute rămân, aceeași oră și etichetă netrimisă nu se pune de două ori, cel mult 200 odată și 300 netrimise; întoarce câte a pus. */
function setReminders(p) {
  if (!Array.isArray(p ?? [])) return [400, { code: "22023" }];
  const t = ms(), at = (r) => Date.parse(r.at);
  for (const r of reminders) r.sent ||= at(r) <= t;
  reminders = reminders.filter((r) => r.sent || at(r) <= t + 600_000);
  const waiting = reminders.filter((r) => !r.sent);
  const fresh = (p ?? []).slice(0, Math.min(200, Math.max(0, 300 - waiting.length)))
    .map((e) => ({ at: e.at, title: (e.title?.trim() || "LaTimp").slice(0, 120), body: (e.body ?? "").slice(0, 300), tag: e.tag?.slice(0, 60) ?? null, mail: e.mail ?? false, sent: false }))
    .filter((e) => at(e) > t - 300_000 && at(e) < t + 400 * 86_400_000 && !waiting.some((r) => at(r) === at(e) && r.tag === e.tag));
  reminders.push(...fresh);
  return [200, fresh.length];
}

function session() {
  n++;
  const a = `at-proba-${n}-${Math.random().toString(36).slice(2)}`, r = `rt-proba-${n}-${Math.random().toString(36).slice(2)}`;
  access.set(a, now() + 3600);
  refresh.set(r, false);
  issued.push(a, r);
  return { access_token: a, token_type: "bearer", expires_in: 3600, expires_at: now() + 3600, refresh_token: r, user: USER };
}

/** [status, corp] */
function api(method, url, body, headers) {
  const path = url.pathname, q = url.searchParams;
  if (path === "/auth/v1/otp") return [200, {}];
  if (path === "/auth/v1/verify") return body?.token === CODE && body.email === USER.email ? [200, session()] : [403, { error_code: "otp_expired" }];
  if (path === "/auth/v1/token" && q.get("grant_type") === "refresh_token") {
    const t = body?.refresh_token;
    if (refresh.get(t) !== false) return [400, { error_code: refresh.has(t) ? "refresh_token_already_used" : "refresh_token_not_found" }];
    refresh.set(t, true);
    return [200, session()];
  }
  if (path === "/auth/v1/logout") return [204, null];
  const bearer = (headers.authorization || "").replace(/^Bearer /, "");
  const anon = bearer === headers.apikey;
  if (!anon && !(access.get(bearer) > now())) return [401, { code: "PGRST301" }];
  if (path === "/rest/v1/app_config") return [200, Object.entries(CONFIG).map(([key, value]) => ({ key, value }))];
  if (path === "/rest/v1/rpc/set_reminders") return anon ? [401, { code: "28000" }] : setReminders(body?.p);
  if (path === "/rest/v1/rpc/register_fcm") {
    const { p_token: token, p_platform: platform, p_lang: lang } = body ?? {};
    if (anon) return [401, { code: "28000" }];
    if (!(token?.length >= 20 && token.length <= 4096) || !["android", "ios"].includes(platform) || !["ro", "en"].includes(lang)) return [400, { code: "23514" }];
    phones = [...phones.filter((x) => x.token !== token), { token, platform, lang }];
    return [204, null];
  }
  if (path === "/rest/v1/fcm_tokens" && method === "DELETE") {
    if (anon) return [401, { code: "42501" }];
    if (!q.get("token")?.startsWith("eq.")) return [400, { code: "21000" }];
    phones = phones.filter((x) => `eq.${x.token}` !== q.get("token"));
    return [204, null];
  }
  if (path === "/rest/v1/family_blobs") {
    if (anon) return method === "POST" ? [401, { code: "42501" }] : [200, []];
    if (method === "GET") {
      const mine = family.get(USER.id)?.group_hash;
      const wanted = (k, v) => !q.has(k) || q.get(k) === `eq.${v}`;
      return [200, [...family].filter(([id, r]) => (id === USER.id || r.group_hash === mine) && wanted("group_hash", r.group_hash) && wanted("user_id", id)).map(([user_id, r]) => ({ user_id, ...r }))];
    }
    if (method === "POST") {
      const { user_id, group_hash, blob } = body ?? {};
      if (user_id !== USER.id) return [403, { code: "42501" }];
      if (!(group_hash?.length >= 16 && group_hash.length <= 128) || !(blob?.length <= 400_000)) return [400, { code: "23514" }];
      if (family.has(user_id) && !(q.get("on_conflict") === "user_id" && (headers.prefer || "").includes("resolution=merge-duplicates"))) return [409, { code: "23505" }];
      family.set(user_id, { group_hash, blob });
      return [201, null];
    }
    if (method === "DELETE") {
      if (!q.get("user_id")?.startsWith("eq.")) return [400, { code: "21000" }];
      const only = q.get("group_hash")?.match(/^in\.\((.*)\)$/)?.[1].split(",");
      if (q.get("user_id") === `eq.${USER.id}` && (!only || only.includes(family.get(USER.id)?.group_hash))) family.delete(USER.id);
      return [204, null];
    }
  }
  if (path === "/rest/v1/user_state") {
    if (anon) return [401, { code: "42501" }];
    const back = (headers.prefer || "").includes("return=representation");
    const mine = q.get("user_id") === `eq.${USER.id}`;
    if (method === "GET") return [200, mine && row ? [{ state: row.state, rev: row.rev }] : []];
    if (method === "POST") {
      if (body?.user_id !== USER.id) return [403, { code: "42501" }];
      if (row) return [409, { code: "23505" }];
      row = { rev: 1, state: body.state };
      return [201, back ? [{ rev: row.rev }] : null];
    }
    if (method === "PATCH") {
      if (!q.get("rev")?.startsWith("eq.")) return [400, { code: "fara_rev" }]; // aplicația nu are voie să scrie fără paza de versiune
      if (!mine || !row || q.get("rev") !== `eq.${row.rev}`) return [200, back ? [] : null];
      row = { rev: row.rev + 1, state: body.state };
      return [200, back ? [{ rev: row.rev }] : null];
    }
  }
  return [404, { code: "not_found" }];
}

function control(method, path, body) {
  if (path === "/_row") return row;
  if (path === "/_log") return log;
  if (path === "/_tokens") return issued;
  if (path === "/_reminders") return reminders;
  if (path === "/_phones") return phones;
  if (path === "/_seen") return { n: heard.filter((t) => t.includes(plain(body.text))).length };
  if (path === "/_family") {
    if (method === "GET") return [...family].map(([user_id, r]) => ({ user_id, ...r }));
    if (body.blob) family.set(body.user_id, { group_hash: body.group_hash, blob: body.blob }); else family.delete(body.user_id);
  }
  if (path === "/_fcm") CONFIG.app = { flags: { fcm: body.on } };
  if (path === "/_clock") ahead = body.now * 1000 - Date.now();
  if (path === "/_seed") { row = { rev: body.rev, state: body.state }; refresh.set(body.refresh, false); issued.push(body.refresh); }
  if (path === "/_edit") { // „alt telefon”: {add:[…], remove:[nume], rename:{vechi:nou}}
    const { add = [], remove = [], rename = {} } = body;
    const items = row.state.items.filter((i) => !remove.includes(i.n)).map((i) => (Object.hasOwn(rename, i.n) ? { ...i, n: rename[i.n] } : i));
    row = { rev: row.rev + 1, state: { ...row.state, items: [...items, ...add], at: Date.now() } };
  }
  if (path === "/_down") down = body.down;
  return { ok: true };
}

http.createServer((req, res) => {
  let raw = "";
  req.setEncoding("utf8");
  req.on("data", (c) => (raw += c));
  req.on("end", () => {
    const url = new URL(req.url, "http://x");
    let status = 200, out;
    try {
      const body = raw ? JSON.parse(raw) : null;
      if (url.pathname.startsWith("/_")) out = control(req.method, url.pathname, body);
      else {
        heard.push(plain(decodeURIComponent(req.url) + JSON.stringify(req.headers) + raw));
        [status, out] = down ? [503, {}] : api(req.method, url, body, req.headers);
        log.push({ m: req.method, p: url.pathname, s: status, t: Date.now(), empty: req.method === "PATCH" && Array.isArray(out) && !out.length, create: url.pathname === "/auth/v1/otp" ? JSON.parse(raw).create_user : undefined, fam: /"fam"\s*:|PROBA-COD-FAMILIE/.test(raw + url.search) });
      }
    } catch (e) {
      console.error(e);
      status = 500; out = {};
    }
    res.setHeader("Date", new Date(ms()).toUTCString());
    res.writeHead(status, out == null ? {} : { "Content-Type": "application/json" });
    res.end(out == null ? undefined : JSON.stringify(out));
  });
}).listen(port, "127.0.0.1", () => console.log(`Supabase fals pe 127.0.0.1:${port}`));
