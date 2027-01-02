// Regulile serverului fals: memento-urile, ca în src/supabase/tests/reminders.sql, familia și documentele: node --test android/tools/fake-supabase.test.mjs
import { spawn } from "node:child_process";
import { after, before, test } from "node:test";
import assert from "node:assert/strict";

const URL_ = "http://127.0.0.1:8798", server = spawn(process.execPath, [new URL("fake-supabase.mjs", import.meta.url).pathname, "8798"]);
before(() => new Promise((ok, fail) => { server.stdout.once("data", ok); server.once("exit", (code) => fail(new Error(`serverul fals s-a oprit (${code})`))); }));
after(() => server.kill());
const T = Date.parse("2027-03-10T10:00:00Z"), at = (min) => new Date(T + min * 60_000).toISOString();
let auth = "anon";
const call = async (method, path, body, prefer) => { const r = await fetch(URL_ + path, { method, headers: { apikey: "anon", authorization: `Bearer ${auth}`, ...(prefer && { prefer }) }, body: body && JSON.stringify(body) }); const t = await r.text(); return { status: r.status, body: t ? JSON.parse(t) : null, date: Date.parse(r.headers.get("date")) }; };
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

test("familia: grupul se vede doar după ce rândul propriu are aceeași amprentă", async () => {
  const table = "/rest/v1/family_blobs", up = `${table}?on_conflict=user_id`, merge = "resolution=merge-duplicates", h = "a".repeat(64), other = "b".repeat(64);
  const group = async (x) => (await call("GET", `${table}?group_hash=eq.${x}&select=user_id,blob`)).body.map((r) => r.user_id);
  await call("POST", "/_family", { user_id: "u-mama", group_hash: h, blob: "m" });
  auth = "anon"; assert.deepEqual(await group(h), []); assert.equal((await call("POST", up, { user_id: "u-ana", group_hash: h, blob: "x" }, merge)).status, 401);
  auth = (await call("POST", "/auth/v1/verify", { email: "ana@test.ro", token: "12345678" })).body.access_token;
  assert.deepEqual(await group(h), []);
  assert.equal((await call("POST", up, { user_id: "u-ana", group_hash: h, blob: "x" }, merge)).status, 201); assert.deepEqual(await group(h), ["u-mama", "u-ana"]);
  assert.equal((await call("POST", table, { user_id: "u-ana", group_hash: other, blob: "x" })).status, 409);
  assert.equal((await call("POST", up, { user_id: "u-mama", group_hash: h, blob: "x" }, merge)).status, 403);
  for (const bad of [{ group_hash: "scurt", blob: "x" }, { group_hash: h, blob: "x".repeat(400_001) }]) assert.equal((await call("POST", up, { user_id: "u-ana", ...bad }, merge)).status, 400);
  await call("POST", up, { user_id: "u-ana", group_hash: other, blob: "y" }, merge); assert.deepEqual(await group(h), []); assert.deepEqual(await group(other), ["u-ana"]);
  const own = async (id) => (await call("GET", `${table}?user_id=eq.${id}&select=group_hash`)).body.map((r) => r.group_hash);
  assert.deepEqual(await own("u-ana"), [other]); assert.deepEqual(await own("u-mama"), []);
  await call("DELETE", `${table}?user_id=eq.u-ana&group_hash=in.(${h},${"c".repeat(64)})`); assert.deepEqual(await own("u-ana"), [other]);
  await call("DELETE", `${table}?user_id=eq.u-ana&group_hash=in.(${h},${other})`); assert.deepEqual(await own("u-ana"), []);
  await call("POST", up, { user_id: "u-ana", group_hash: other, blob: "y" }, merge);
  await call("DELETE", `${table}?user_id=eq.u-mama`); assert.equal((await call("DELETE", `${table}?user_id=eq.u-ana`)).status, 204);
  assert.deepEqual((await call("GET", "/_family")).body.map((r) => r.user_id), ["u-mama"]);
  const seen = async (text) => (await call("POST", "/_seen", { text })).body.n;
  await call("POST", up, { user_id: "u-ana", group_hash: other, blob: "cod abcde-23456" }, merge); assert.equal(await seen("ABCDE23456"), 1); assert.equal(await seen("ABCDE23457"), 0);
});

test("documentele: coșul privat, fiecare cont doar în dosarul lui", async () => {
  const at = "/storage/v1/object/", id = "0123456789abcdef".repeat(2), mine = `u-ana/${id}`, other = `u-mama/${id}`;
  const send = async (name, type, size, head = {}) => { const r = await fetch(`${URL_}${at}attachments/${name}`, { method: "POST", headers: { apikey: "anon", authorization: `Bearer ${auth}`, "content-type": type, ...head }, body: Buffer.alloc(size, 0xff) }); return [r.status, (await r.json()).statusCode]; };
  const sign = async (name) => (await call("POST", `${at}sign/attachments/${name}`, { expiresIn: 120 })).body, names = async () => (await call("GET", "/_files")).body.map((f) => f.name);
  await call("POST", "/_files", { name: other, type: "application/pdf", text: "al mamei" });
  auth = "anon"; assert.deepEqual(await send(mine, "application/pdf", 10), [400, "403"]); assert.equal((await sign(other)).statusCode, "404");
  auth = "expirat"; assert.deepEqual(await send(mine, "application/pdf", 10), [400, "403"]);
  auth = (await call("POST", "/auth/v1/verify", { email: "ana@test.ro", token: "12345678" })).body.access_token;
  assert.deepEqual(await send(other, "application/pdf", 10), [400, "403"]); assert.deepEqual(await send(mine, "text/plain", 10), [400, "415"]); assert.deepEqual(await send(mine, "application/pdf", 5_242_881), [400, "413"]);
  assert.deepEqual(await send(mine, "application/pdf", 5_242_880), [200, undefined]); assert.deepEqual(await send(mine, "image/jpeg", 10), [400, "409"]); assert.deepEqual(await send(mine, "image/heic", 10, { "x-upsert": "true" }), [200, undefined]);
  const link = (await sign(mine)).signedURL, get = () => fetch(`${URL_}/storage/v1${link}`), r = await get();
  assert.equal(r.status, 200); assert.equal(r.headers.get("content-type"), "image/heic"); assert.deepEqual([...new Uint8Array(await r.arrayBuffer())], Array(10).fill(0xff));
  assert.equal((await sign(other)).statusCode, "404"); assert.equal((await fetch(`${URL_}/storage/v1${link}x`)).status, 400);
  await call("POST", "/_clock", { now: r.headers.get("date") ? Date.parse(r.headers.get("date")) / 1000 + 121 : 0 }); assert.equal((await get()).status, 400);
  const gone = await call("DELETE", `${at}attachments`, { prefixes: [mine, other, "u-ana/lipsa"] }); assert.deepEqual(gone.body.map((f) => f.name), [mine]); assert.deepEqual(await names(), [other]);
  await send(mine, "application/pdf", 10); assert.equal((await (await fetch(`${URL_}/_file/${mine}`)).arrayBuffer()).byteLength, 10);
  await call("POST", "/_user", { id: "u-mama", email: "mama@test.ro" }); assert.equal((await sign(other)).statusCode, "403"); // sesiunea contului dinainte
  auth = (await call("POST", "/auth/v1/verify", { email: "mama@test.ro", token: "12345678" })).body.access_token;
  assert.equal((await sign(mine)).statusCode, "404"); assert.ok((await sign(other)).signedURL); assert.deepEqual((await call("GET", "/rest/v1/user_state?user_id=eq.u-mama")).body, []);
  await call("POST", "/_files", { clear: true }); assert.deepEqual(await names(), []);
});

test("conținutul din panou ajunge la aplicație așa cum e pus", async () => {
  const content = { fallback_ideas: ["Acasă | Titlu | Text | gratis"] };
  await call("POST", "/_content", content);
  auth = "anon"; assert.deepEqual((await call("GET", "/rest/v1/app_config")).body.find((r) => r.key === "content").value, content);
});
