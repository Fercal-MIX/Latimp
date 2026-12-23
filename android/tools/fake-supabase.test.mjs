// Regulile de memento-uri ale serverului fals, ca în src/supabase/tests/reminders.sql: node --test android/tools/fake-supabase.test.mjs
import { spawn } from "node:child_process";
import { after, before, test } from "node:test";
import assert from "node:assert/strict";

const URL_ = "http://127.0.0.1:8798", server = spawn(process.execPath, [new URL("fake-supabase.mjs", import.meta.url).pathname, "8798"]);
before(() => new Promise((ok, fail) => { server.stdout.once("data", ok); server.once("exit", (code) => fail(new Error(`serverul fals s-a oprit (${code})`))); }));
after(() => server.kill());
const T = Date.parse("2027-03-10T10:00:00Z"), at = (min) => new Date(T + min * 60_000).toISOString();
let auth = "anon";
const call = async (method, path, body) => { const r = await fetch(URL_ + path, { method, headers: { apikey: "anon", authorization: `Bearer ${auth}` }, body: body && JSON.stringify(body) }); const t = await r.text(); return { status: r.status, body: t ? JSON.parse(t) : null, date: Date.parse(r.headers.get("date")) }; };
const plan = (...l) => call("POST", "/rest/v1/rpc/set_reminders", { p: l.map(([min, tag]) => ({ at: at(min), title: tag, body: "b", tag, mail: false })) });
const rows = async () => (await call("GET", "/_reminders")).body.map((r) => r.tag);

test("memento-urile și telefoanele", async () => {
  await call("POST", "/_clock", { now: T / 1000 });
  assert.equal((await plan([60, "a"])).status, 401); // fără cont
  auth = (await call("POST", "/auth/v1/verify", { email: "ana@test.ro", token: "12345678" })).body.access_token;
  const first = await plan([5, "minut"], [60, "a"], [120, "b"], [-10, "trecut"]);
  assert.equal(first.body, 3); assert.equal(first.date, T);
  assert.equal((await plan([5, "minut"], [60, "a"])).body, 1); // „minut” a rămas de data trecută, „b” dispare
  assert.deepEqual(await rows(), ["minut", "a"]);
  await call("POST", "/_clock", { now: T / 1000 + 3600 });
  assert.equal((await call("GET", "/rest/v1/user_state")).status, 401); // și tokenul expiră după ora serverului
  auth = (await call("POST", "/auth/v1/verify", { email: "ana@test.ro", token: "12345678" })).body.access_token;
  assert.equal((await plan()).body, 0); assert.deepEqual(await rows(), ["minut", "a"]); // trimise deja
  assert.equal((await call("POST", "/rest/v1/rpc/register_fcm", { p_token: "scurt", p_platform: "android", p_lang: "ro" })).status, 400);
  const token = "proba:token-fals-0123456789";
  for (let i = 0; i < 2; i++) assert.equal((await call("POST", "/rest/v1/rpc/register_fcm", { p_token: token, p_platform: "android", p_lang: "ro" })).status, 204);
  assert.deepEqual((await call("GET", "/_phones")).body, [{ token, platform: "android", lang: "ro" }]);
  assert.equal((await call("DELETE", `/rest/v1/fcm_tokens?token=eq.${encodeURIComponent(token)}`)).status, 204);
  assert.deepEqual((await call("GET", "/_phones")).body, []);
});

test("plafoanele programului", async () => {
  await call("POST", "/_clock", { now: T / 1000 + 86_400 }); // tot ce era a trecut
  auth = (await call("POST", "/auth/v1/verify", { email: "ana@test.ro", token: "12345678" })).body.access_token;
  const day = 1440, many = (n, from) => Array.from({ length: n }, (_, i) => [day + from + i / 60, `m${from}-${i}`]);
  assert.equal((await plan([401 * day - 1, "la limită"], [401 * day + 1, "prea departe"])).body, 1);
  assert.equal((await plan(...many(201, 60))).body, 200); // cel mult 200 odată
  assert.equal((await plan(...many(150, 5))).body, 150); // în următoarele 10 minute: rămân la trimiterea următoare
  assert.equal((await plan(...many(200, 60))).body, 150); // cel mult 300 netrimise
});
