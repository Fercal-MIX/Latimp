// Supabase fals pentru proba pe emulator: node fake-supabase.mjs <port>. Imită doar ce folosesc cloud/Supa.kt și CloudSync.kt.
// Un singur cont. Codul bun e 12345678. Refresh tokenul se rotește: a doua folosire dă 400. Token de acces necunoscut sau expirat: 401.
// Un rând `user_state`: `rev` crește la fiecare UPDATE (ca triggerul real); spre deosebire de el, `fam` NU e șters, ca proba să arate că aplicația nu-l trimite.
// Fără date reale: nimic din producție nu ajunge aici.
// Comenzi pentru script: POST /_seed {rev,state,refresh}, POST /_edit {add,remove,rename}, POST /_down {down}, GET /_row, /_log, /_tokens.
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
const now = () => Math.floor(Date.now() / 1000);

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
        [status, out] = down ? [503, {}] : api(req.method, url, body, req.headers);
        log.push({ m: req.method, p: url.pathname, s: status, t: Date.now(), empty: req.method === "PATCH" && Array.isArray(out) && !out.length, fam: /"fam"\s*:|PROBA-COD-FAMILIE/.test(raw + url.search) });
      }
    } catch (e) {
      console.error(e);
      status = 500; out = {};
    }
    res.writeHead(status, out == null ? {} : { "Content-Type": "application/json" });
    res.end(out == null ? undefined : JSON.stringify(out));
  });
}).listen(port, "127.0.0.1", () => console.log(`Supabase fals pe 127.0.0.1:${port}`));
