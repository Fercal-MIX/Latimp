// LaTimp: semnează manifestul actualizărilor din aplicație (latimp-web.json).
// Cheia privată o generează funcția la prima folosire și stă doar în Vault (public.ota_key, doar service_role); nu e în GitHub.
// Semnează numai pentru workflow-ul Android rulat pe main în depozitul Fercal-MIX/Latimp,
// dovedit cu tokenul OIDC emis de GitHub Actions (nu se poate obține din afara unui workflow al depozitului).
// Aplicația verifică semnătura cu cheia publică din cod înainte să descarce ceva.
import { createRemoteJWKSet, jwtVerify } from "npm:jose@5.9.6";
import { createClient } from "npm:@supabase/supabase-js@2.45.4";

const REPO = "Fercal-MIX/Latimp";
const AUD = "latimp-ota";
const ISS = "https://token.actions.githubusercontent.com";
const JWKS = createRemoteJWKSet(new URL(ISS + "/.well-known/jwks"));
const URLS = ["https://raw.githubusercontent.com/" + REPO + "/", "https://github.com/" + REPO + "/releases/download/ota-latest/"];

const json = (b: unknown, s = 200) => new Response(JSON.stringify(b), { status: s, headers: { "Content-Type": "application/json" } });

const b64 = (b: ArrayBuffer) => btoa(String.fromCharCode(...new Uint8Array(b)));
let KEY: CryptoKey | null = null, PUB = "";
async function key() {
  if (KEY) return { key: KEY, pub: PUB };
  const db = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, { auth: { persistSession: false } });
  let { data, error } = await db.rpc("ota_key", {});
  if (error) throw error;
  if (!data?.priv) {
    // prima folosire: perechea de chei se face aici și cheia privată merge direct în Vault
    const kp = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
    const priv = b64(await crypto.subtle.exportKey("pkcs8", kp.privateKey));
    const pub = b64(await crypto.subtle.exportKey("spki", kp.publicKey));
    ({ data, error } = await db.rpc("ota_key", { p_priv: priv, p_pub: pub }));
    if (error || !data?.priv) throw error || new Error("init");
  }
  const der = Uint8Array.from(atob(data.priv), (c) => c.charCodeAt(0));
  KEY = await crypto.subtle.importKey("pkcs8", der, { name: "ECDSA", namedCurve: "P-256" }, false, ["sign"]);
  PUB = data.pub || "";
  return { key: KEY, pub: PUB };
}

// manifestul semnat: ["latimp-ota-v1", build, native, web.url, web.sha256, apk.url, notes[]]
function valid(p: unknown): p is [string, string, string, string, string, string, string[]] {
  if (!Array.isArray(p) || p.length !== 7 || p[0] !== "latimp-ota-v1") return false;
  const [, build, native, web, sha, apk, notes] = p;
  if (typeof build !== "string" || !/^\d+\.\d+\.\d+$/.test(build)) return false;
  if (typeof native !== "string" || native.length > 128) return false;
  if (typeof web !== "string" || !URLS.some((u) => web.startsWith(u))) return false;
  if (typeof sha !== "string" || !/^[0-9a-f]{64}$/.test(sha)) return false;
  if (typeof apk !== "string" || (apk && !URLS.some((u) => apk.startsWith(u)))) return false;
  if (!Array.isArray(notes) || notes.length > 5 || notes.some((n) => typeof n !== "string" || n.length > 300)) return false;
  return true;
}

Deno.serve(async (req) => {
  // cheia publică (o pune aplicația în cod); nu dezvăluie nimic secret
  if (req.method === "GET") {
    try { return json({ kid: "k1", spki: (await key()).pub }); } catch (_) { return json({ err: "key" }, 500); }
  }
  if (req.method !== "POST") return json({ err: "method" }, 405);
  const tok = (req.headers.get("authorization") || "").replace(/^Bearer\s+/i, "");
  let claims: Record<string, unknown>;
  try {
    ({ payload: claims } = await jwtVerify(tok, JWKS, { issuer: ISS, audience: AUD }));
  } catch (_) {
    return json({ err: "token" }, 401);
  }
  const wf = String(claims.job_workflow_ref || claims.workflow_ref || "");
  if (claims.repository !== REPO || claims.ref !== "refs/heads/main" || claims.event_name !== "push" ||
      !wf.startsWith(REPO + "/.github/workflows/android.yml@refs/heads/main")) {
    return json({ err: "not allowed" }, 403);
  }
  let body: { payload?: string };
  try { body = await req.json(); } catch (_) { return json({ err: "body" }, 400); }
  const s = String(body.payload || "");
  if (s.length > 8000) return json({ err: "size" }, 400);
  let p: unknown;
  try { p = JSON.parse(s); } catch (_) { return json({ err: "payload" }, 400); }
  if (!valid(p) || JSON.stringify(p) !== s) return json({ err: "payload" }, 400);
  try {
    const sig = new Uint8Array(await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, (await key()).key, new TextEncoder().encode(s)));
    return json({ sig: b64(sig.buffer), kid: "k1" });
  } catch (_) {
    return json({ err: "sign" }, 500);
  }
});
